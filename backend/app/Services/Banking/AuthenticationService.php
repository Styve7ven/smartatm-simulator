<?php

namespace App\Services\Banking;

use App\Enums\AccountStatus;
use App\Enums\CardStatus;
use App\Enums\SessionEndReason;
use App\Exceptions\Banking\BankingException;
use App\Models\Atm;
use App\Models\Card;
use Illuminate\Support\Facades\DB;

class AuthenticationService
{
    public function __construct(
        private readonly AtmSessionService $sessionService
    ) {
    }

    /**
     * Authenticate a bank card on an ATM terminal.
     */
    public function login(
        string $cardNumber,
        #[\SensitiveParameter]
        string $pin,
        string $terminalCode
    ): array {
        $result = DB::transaction(
            function () use (
                $cardNumber,
                $pin,
                $terminalCode
            ) {
                $atm = Atm::query()
                    ->where(
                        'terminal_code',
                        $terminalCode
                    )
                    ->lockForUpdate()
                    ->first();

                if (!$atm) {
                    return BankingException::atmNotFound();
                }

                if (!$atm->isOperational()) {
                    return BankingException::atmUnavailable();
                }

                $card = Card::query()
                    ->where(
                        'card_number',
                        $cardNumber
                    )
                    ->lockForUpdate()
                    ->first();

                if (!$card) {
                    return BankingException::invalidCredentials();
                }

                if ($card->isBlocked()) {
                    return BankingException::cardBlocked();
                }

                if ($card->isExpired()) {
                    return BankingException::cardExpired();
                }

                if (!$card->isActive()) {
                    return BankingException::cardInactive();
                }

                $customer = $card->customer()
                    ->lockForUpdate()
                    ->first();

                if (!$customer || !$customer->isActive()) {
                    return BankingException::customerInactive();
                }

                if (!$card->verifyPin($pin)) {
                    return $this->registerFailedAttempt(
                        $card
                    );
                }

                // A valid PIN resets the failed attempts.
                $card->failed_pin_attempts = 0;
                $card->save();

                // Only active accounts owned by the cardholder.
                $accounts = $card->accounts()
                    ->where(
                        'accounts.customer_id',
                        $card->customer_id
                    )
                    ->where(
                        'accounts.status',
                        AccountStatus::ACTIVE->value
                    )
                    ->orderByDesc(
                        'card_accounts.is_default'
                    )
                    ->orderBy('accounts.id')
                    ->get();

                if ($accounts->isEmpty()) {
                    return BankingException::noActiveAccounts();
                }

                // Close previous sessions before opening a new one.
                $this->sessionService->terminateCardSessions(
		    $card,
		    SessionEndReason::SESSION_REPLACED
		);

                $card->last_used_at = now();
                $card->save();

                $atm->last_seen_at = now();
                $atm->save();

                $sessionResult =
                    $this->sessionService->createSession(
                        $card,
                        $atm
                    );

                return [
                    'customer' => $customer,
                    'card' => $card,
                    'accounts' => $accounts,
                    'atm' => $atm,
                    'session' => $sessionResult['session'],
                    'access_token' =>
                        $sessionResult['access_token'],
                    'token_type' =>
                        $sessionResult['token_type'],
                ];
            },
            3
        );

        // Throw business errors only after the transaction
        // has committed the failed PIN attempts.
        if ($result instanceof BankingException) {
            throw $result;
        }

        return $result;
    }

    /**
     * Persist a failed PIN attempt and block the card
     * when the configured limit is reached.
     *
     * Must be called inside a transaction holding
     * an exclusive lock on the card.
     */
    private function registerFailedAttempt(
        Card $card
    ): BankingException {
        $maxAttempts = max(
            1,
            (int) config(
                'smartatm.security.max_pin_attempts',
                3
            )
        );

        $card->failed_pin_attempts = min(
            $maxAttempts,
            $card->failed_pin_attempts + 1
        );

        if (
            $card->failed_pin_attempts >= $maxAttempts
        ) {
            $card->status = CardStatus::BLOCKED;
            $card->blocked_at = now();
            $card->save();

            $this->sessionService->terminateCardSessions(
                $card,
                SessionEndReason::SECURITY_VIOLATION
            );

            return BankingException::cardBlocked();
        }

        $card->save();

        return BankingException::invalidCredentials();
    }
}
