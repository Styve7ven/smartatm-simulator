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

final class WithdrawalService
{
    public function withdraw(
        AtmSession $authenticatedSession,
        int $accountId,
        string $amount,
        string $idempotencyKey
    ): Transaction {
        $amount = bcadd($amount, '0', 2);

        try {
            return DB::transaction(function () use (
                $authenticatedSession,
                $accountId,
                $amount,
                $idempotencyKey
            ) {
                // Lock the terminal.
                $atm = Atm::query()
                    ->lockForUpdate()
                    ->find($authenticatedSession->atm_id);

                if (!$atm || !$atm->isOperational()) {
                    throw BankingException::atmUnavailable();
                }

                // Lock the authenticated card.
                $card = Card::query()
                    ->lockForUpdate()
                    ->find($authenticatedSession->card_id);

                if (!$card) {
                    throw BankingException::sessionInvalid();
                }

                // Revalidate the session inside the transaction.
                $session = AtmSession::query()
                    ->lockForUpdate()
                    ->find($authenticatedSession->id);

                if (
                    !$session
                    || $session->card_id !== $card->id
                    || $session->atm_id !== $atm->id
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
                    (int) config(
                        'smartatm.security.idle_timeout_seconds',
                        120
                    )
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

                // Lock the bank account.
                $account = Account::query()
                    ->where('customer_id', $card->customer_id)
                    ->lockForUpdate()
                    ->find($accountId);

                if (!$account) {
                    throw new BankingException(
                        ApiCode::ACCOUNT_NOT_FOUND,
                        'Bank account not found.',
                        404
                    );
                }

                // Verify the card-account association.
                $association = DB::table('card_accounts')
                    ->where('card_id', $card->id)
                    ->where('account_id', $account->id)
                    ->lockForUpdate()
                    ->first();

                if (!$association) {
                    throw new BankingException(
                        ApiCode::ACCOUNT_NOT_FOUND,
                        'Bank account not found.',
                        404
                    );
                }

                // Check whether this operation already exists.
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

                if (!$account->isActive()) {
                    throw new BankingException(
                        ApiCode::ACCOUNT_INACTIVE,
                        'This bank account is inactive.',
                        409
                    );
                }

                $currency = $account->currency->value;

                $rules = config(
                    "smartatm.banking.withdrawal.{$currency}"
                );

                if (!is_array($rules)) {
                    throw new BankingException(
                        ApiCode::UNSUPPORTED_CURRENCY,
                        'This currency is not supported.',
                        422
                    );
                }

                $this->validateAmount($amount, $rules);

                $fee = $rules['fee'];

                $totalDebit = bcadd(
                    $amount,
                    $fee,
                    2
                );

                if (!$account->hasSufficientBalance($totalDebit)) {
                    throw new BankingException(
                        ApiCode::INSUFFICIENT_BALANCE,
                        'Insufficient account balance.',
                        409
                    );
                }

                $balanceBefore = $account->balance;

                $balanceAfter = bcsub(
                    $balanceBefore,
                    $totalDebit,
                    2
                );

                // Update the balance without mass assignment.
                $account->balance = $balanceAfter;

                $account->save();

                // Record the completed financial movement.
                return Transaction::query()->create([
                    'reference' => $this->generateReference(),
                    'idempotency_key' => $idempotencyKey,
                    'account_id' => $account->id,
                    'card_id' => $card->id,
                    'atm_id' => $atm->id,
                    'atm_session_id' => $session->id,
                    'type' => TransactionType::WITHDRAWAL,
                    'currency' => $account->currency,
                    'amount' => $amount,
                    'fee' => $fee,
                    'balance_before' => $balanceBefore,
                    'balance_after' => $balanceAfter,
                    'status' => TransactionStatus::COMPLETED,
                ]);
            }, 3);

        } catch (UniqueConstraintViolationException $exception) {

            // The SQL transaction has already been rolled back.
            // Handle a concurrent use of the same idempotency key.
            $existing = Transaction::query()
                ->where('idempotency_key', $idempotencyKey)
                ->first();

            if (!$existing) {
                throw $exception;
            }

            return $this->resolveExistingTransaction(
                $existing,
                $authenticatedSession,
                $accountId,
                $amount
            );
        }
    }

    private function validateAmount(
        string $amount,
        array $rules
    ): void {
        $belowMinimum = bccomp(
            $amount,
            $rules['minimum'],
            2
        ) < 0;

        $aboveMaximum = bccomp(
            $amount,
            $rules['maximum'],
            2
        ) > 0;

        $invalidMultiple = bccomp(
            bcmod($amount, $rules['multiple'], 2),
            '0.00',
            2
        ) !== 0;

        if (
            $belowMinimum
            || $aboveMaximum
            || $invalidMultiple
        ) {
            throw new BankingException(
                ApiCode::INVALID_WITHDRAWAL_AMOUNT,
                'The withdrawal amount does not meet the allowed limits or denominations.',
                422
            );
        }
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
            && $transaction->type === TransactionType::WITHDRAWAL
            && $transaction->isCompleted()
            && bccomp(
                $transaction->amount,
                $amount,
                2
            ) === 0;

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
        return 'TXN-'
            . now()->format('Ymd')
            . '-'
            . strtoupper(Str::random(20));
    }

    public function reconcile(
	    AtmSession $authenticatedSession,
	    string $originalSessionUuid,
	    int $accountId,
	    string $amount,
	    string $idempotencyKey
	): array {
	    $amount = bcadd($amount, '0', 2);

	    return DB::transaction(function () use (
		$authenticatedSession,
		$originalSessionUuid,
		$accountId,
		$amount,
		$idempotencyKey
	    ) {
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

		$currentSession = AtmSession::query()
		    ->lockForUpdate()
		    ->find($authenticatedSession->id);

		if (
		    !$currentSession
		    || $currentSession->card_id !== $card->id
		    || $currentSession->atm_id !== $atm->id
		    || $currentSession->personal_access_token_id
		        !== $authenticatedSession->personal_access_token_id
		    || !$currentSession->isActive()
		) {
		    throw BankingException::sessionInvalid();
		}

		if ($currentSession->hasTimedOut(
		    (int) config(
		        'smartatm.security.idle_timeout_seconds',
		        120
		    )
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

		/*
		 * Retrieve and lock the original session.
		 */

		$originalSession = AtmSession::query()
		    ->where('session_uuid', $originalSessionUuid)
		    ->where('card_id', $card->id)
		    ->where('atm_id', $atm->id)
		    ->lockForUpdate()
		    ->first();

		if (!$originalSession) {
		    throw new BankingException(
		        ApiCode::TRANSACTION_NOT_FOUND,
		        'Withdrawal operation not found.',
		        404
		    );
		}

		/*
		 * Validate current account ownership.
		 */

		$customer = Customer::query()
		    ->lockForUpdate()
		    ->find($card->customer_id);

		if (!$customer || !$customer->isActive()) {
		    throw BankingException::customerInactive();
		}

		$account = Account::query()
		    ->where('customer_id', $customer->id)
		    ->lockForUpdate()
		    ->find($accountId);

		if (!$account) {
		    throw new BankingException(
		        ApiCode::ACCOUNT_NOT_FOUND,
		        'Bank account not found.',
		        404
		    );
		}

		$association = DB::table('card_accounts')
		    ->where('card_id', $card->id)
		    ->where('account_id', $account->id)
		    ->lockForUpdate()
		    ->first();

		if (!$association) {
		    throw new BankingException(
		        ApiCode::ACCOUNT_NOT_FOUND,
		        'Bank account not found.',
		        404
		    );
		}

		/*
		 * Search for the original financial transaction.
		 */

		$existing = Transaction::query()
		    ->where('idempotency_key', $idempotencyKey)
		    ->lockForUpdate()
		    ->first();

		if ($existing) {

		    $transaction = $this->resolveExistingTransaction(
		        $existing,
		        $originalSession,
		        $accountId,
		        $amount
		    );

		    return [
		        'status' => 'COMPLETED',
		        'transaction' => $transaction,
		    ];
		}

		/*
		 * The original session must no longer be capable
		 * of executing the pending withdrawal.
		 */

		if (!$originalSession->isActive()) {
		    return [
		        'status' => 'NOT_EXECUTED',
		        'transaction' => null,
		    ];
		}

		return [
		    'status' => 'UNRESOLVED',
		    'transaction' => null,
		];

	    }, 3);
	}
}
