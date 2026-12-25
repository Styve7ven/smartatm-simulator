<?php

namespace App\Services\Banking;

use App\Enums\ApiCode;
use App\Enums\TransactionStatus;
use App\Enums\TransactionType;
use App\Exceptions\Banking\BankingException;
use App\Models\Account;
use App\Models\Atm;
use App\Models\AtmSession;
use App\Models\Card;
use App\Models\Customer;
use App\Models\Transaction;
use Illuminate\Database\UniqueConstraintViolationException;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use RuntimeException;

final class DepositService
{
    // Maximum representable amount in the transactions DECIMAL(19,2).
    private const MAX_LEDGER_BALANCE = '99999999999999999.99';

    public function deposit(
        AtmSession $authenticatedSession,
        int $accountId,
        string $amount,
        string $idempotencyKey
    ): Transaction {
        $amount = $this->normalizeAmount($amount);
        $idempotencyKey = strtolower($idempotencyKey);

        try {
            return DB::transaction(
                fn () => $this->executeDeposit(
                    $authenticatedSession,
                    $accountId,
                    $amount,
                    $idempotencyKey
                ),
                3
            );
        } catch (UniqueConstraintViolationException $exception) {
            // The first transaction has been rolled back. Re-run the access
            // checks and only resolve an existing matching deposit.
            return DB::transaction(
                fn () => $this->executeDeposit(
                    $authenticatedSession,
                    $accountId,
                    $amount,
                    $idempotencyKey,
                    $exception
                ),
                3
            );
        }
    }

    /**
     * Inspect a previous deposit without creating a transaction or credit.
     *
     * @return array{status: string, transaction: Transaction|null}
     */
    public function reconcile(
        AtmSession $authenticatedSession,
        string $originalSessionUuid,
        int $accountId,
        string $amount,
        string $idempotencyKey
    ): array {
        $amount = $this->normalizeAmount($amount);
        $idempotencyKey = strtolower($idempotencyKey);

        if (bccomp($amount, '0.00', 2) <= 0) {
            throw $this->invalidAmount('The deposit amount must be positive.');
        }

        return DB::transaction(function () use (
            $authenticatedSession,
            $originalSessionUuid,
            $accountId,
            $amount,
            $idempotencyKey
        ) {
            [$atm, $card] = $this->lockAuthenticatedContext(
                $authenticatedSession
            );

            // Serialize reconciliation with deposits on the same terminal.
            $originalSession = AtmSession::query()
                ->where('session_uuid', $originalSessionUuid)
                ->where('card_id', $card->id)
                ->where('atm_id', $atm->id)
                ->lockForUpdate()
                ->first();

            if (!$originalSession) {
                throw new BankingException(
                    ApiCode::TRANSACTION_NOT_FOUND,
                    'Deposit operation not found.',
                    404
                );
            }

            // Recheck account ownership and the card/account association.
            // Do not apply current deposit limits to an historical operation.
            $this->lockAuthorizedAccount($card, $accountId);

            $existing = Transaction::query()
                ->where('idempotency_key', $idempotencyKey)
                ->lockForUpdate()
                ->first();

            if ($existing) {
                return [
                    'status' => 'COMPLETED',
                    'transaction' => $this->resolveExistingTransaction(
                        $existing,
                        $originalSession,
                        $accountId,
                        $amount
                    ),
                ];
            }

            // Only a session that cannot execute the original request may
            // yield NOT_EXECUTED. An active session remains unresolved.
            return [
                'status' => $originalSession->isActive()
                    ? 'UNRESOLVED'
                    : 'NOT_EXECUTED',
                'transaction' => null,
            ];
        }, 3);
    }

    private function executeDeposit(
        AtmSession $authenticatedSession,
        int $accountId,
        string $amount,
        string $idempotencyKey,
        ?UniqueConstraintViolationException $duplicateFailure = null
    ): Transaction {
        [$atm, $card, $session] = $this->lockAuthenticatedContext(
            $authenticatedSession
        );

        $account = $this->lockAuthorizedAccount($card, $accountId);

        $existing = Transaction::query()
            ->where('idempotency_key', $idempotencyKey)
            ->lockForUpdate()
            ->first();

        if ($existing) {
            return $this->resolveExistingTransaction(
                $existing,
                $session,
                $accountId,
                $amount
            );
        }

        // A different unique constraint may have failed (e.g. a reference
        // collision). The recovery path must never create a new deposit.
        if ($duplicateFailure !== null) {
            throw $duplicateFailure;
        }

        if (!$account->isActive()) {
            throw new BankingException(
                ApiCode::ACCOUNT_INACTIVE,
                'This bank account is inactive.',
                409
            );
        }

        $currency = $account->currency->value;
        $rules = config("smartatm.banking.deposit.{$currency}");

        if (!is_array($rules)) {
            throw new BankingException(
                ApiCode::UNSUPPORTED_CURRENCY,
                'This currency is not supported.',
                422
            );
        }

        $this->validateAmount($amount, $rules);

        // Fees are configured on the server, never taken from the request.
        $fee = $rules['fee'] ?? null;

        if (!is_string($fee)
            || !preg_match('/\A[0-9]{1,17}(\.[0-9]{1,2})?\z/', $fee)
            || bccomp($fee, $amount, 2) >= 0
        ) {
            throw new RuntimeException('Invalid deposit fee configuration.');
        }

        $fee = bcadd($fee, '0', 2);
        $netCredit = bcsub($amount, $fee, 2);

        $balanceBefore = $account->balance;
        $balanceAfter = bcadd($balanceBefore, $netCredit, 2);

        if (bccomp($balanceAfter, self::MAX_LEDGER_BALANCE, 2) > 0) {
            throw $this->invalidAmount(
                'The deposit would exceed the supported ledger balance.'
            );
        }

        // The account update and ledger insert are in the same SQL transaction.
        $account->balance = $balanceAfter;
        $account->save();

        return Transaction::query()->create([
            'reference' => $this->generateReference(),
            'idempotency_key' => $idempotencyKey,
            'account_id' => $account->id,
            'card_id' => $card->id,
            'atm_id' => $atm->id,
            'atm_session_id' => $session->id,
            'type' => TransactionType::DEPOSIT,
            'currency' => $account->currency,
            'amount' => $amount,
            'fee' => $fee,
            'balance_before' => $balanceBefore,
            'balance_after' => $balanceAfter,
            'status' => TransactionStatus::COMPLETED,
        ]);
    }

    /**
     * Use the same locking order and access checks as WithdrawalService.
     *
     * @return array{0: Atm, 1: Card, 2: AtmSession}
     */
    private function lockAuthenticatedContext(
        AtmSession $authenticatedSession
    ): array {
        $atm = Atm::query()
            ->lockForUpdate()
            ->find($authenticatedSession->atm_id);

        if (!$atm || !$atm->isOperational()) {
            throw BankingException::atmUnavailable();
        }

        $card = Card::query()
            ->lockForUpdate()
            ->find($authenticatedSession->card_id);

        if (!$card) {
            throw BankingException::sessionInvalid();
        }

        $session = AtmSession::query()
            ->lockForUpdate()
            ->find($authenticatedSession->id);

        if (!$session
            || $session->card_id !== $card->id
            || $session->atm_id !== $atm->id
            || $session->personal_access_token_id === null
            || $session->personal_access_token_id
                !== $authenticatedSession->personal_access_token_id
        ) {
            throw BankingException::sessionInvalid();
        }

        if ($session->isExpired()) {
            throw BankingException::sessionExpired();
        }

        if (!$session->isActive()) {
            throw BankingException::sessionInvalid();
        }

        if ($session->hasTimedOut(
            (int) config('smartatm.security.idle_timeout_seconds', 120)
        )) {
            throw BankingException::sessionTimeout();
        }

        if ($card->isBlocked()) {
            throw BankingException::cardBlocked();
        }

        if ($card->isExpired()) {
            throw BankingException::cardExpired();
        }

        if (!$card->isActive()) {
            throw BankingException::cardInactive();
        }

        $customer = Customer::query()
            ->lockForUpdate()
            ->find($card->customer_id);

        if (!$customer || !$customer->isActive()) {
            throw BankingException::customerInactive();
        }

        return [$atm, $card, $session];
    }

    private function lockAuthorizedAccount(
        Card $card,
        int $accountId
    ): Account {
        $account = Account::query()
            ->where('customer_id', $card->customer_id)
            ->lockForUpdate()
            ->find($accountId);

        if (!$account) {
            throw $this->accountNotFound();
        }

        $association = DB::table('card_accounts')
            ->where('card_id', $card->id)
            ->where('account_id', $account->id)
            ->lockForUpdate()
            ->first();

        if (!$association) {
            throw $this->accountNotFound();
        }

        return $account;
    }

    private function accountNotFound(): BankingException
    {
        return new BankingException(
            ApiCode::ACCOUNT_NOT_FOUND,
            'Bank account not found.',
            404
        );
    }

    private function normalizeAmount(string $amount): string
    {
        // Reject excess precision even if the service is called directly.
        if (!preg_match('/\A[0-9]{1,17}(\.[0-9]{1,2})?\z/', $amount)) {
            throw $this->invalidAmount('The amount must be a valid decimal value.');
        }

        return bcadd($amount, '0', 2);
    }

    private function validateAmount(string $amount, array $rules): void
    {
        if (bccomp($amount, $rules['minimum'], 2) < 0
            || bccomp($amount, $rules['maximum'], 2) > 0
            || bccomp(bcmod($amount, $rules['multiple'], 2), '0.00', 2) !== 0
        ) {
            throw $this->invalidAmount(
                'The deposit amount does not meet the allowed limits or denominations.'
            );
        }
    }

    private function invalidAmount(string $message): BankingException
    {
        return new BankingException(
            ApiCode::INVALID_DEPOSIT_AMOUNT,
            $message,
            422
        );
    }

    private function resolveExistingTransaction(
        Transaction $transaction,
        AtmSession $session,
        int $accountId,
        string $amount
    ): Transaction {
        $matches = $transaction->card_id === $session->card_id
            && $transaction->atm_id === $session->atm_id
            && $transaction->atm_session_id === $session->id
            && $transaction->account_id === $accountId
            && $transaction->type === TransactionType::DEPOSIT
            && $transaction->isCompleted()
            && bccomp($transaction->amount, $amount, 2) === 0;

        if (!$matches) {
            throw new BankingException(
                ApiCode::IDEMPOTENCY_CONFLICT,
                'This idempotency key belongs to another operation.',
                409
            );
        }

        return $transaction;
    }

    private function generateReference(): string
    {
        return 'TXN-' . now()->format('Ymd') . '-'
            . strtoupper(Str::random(20));
    }
}
