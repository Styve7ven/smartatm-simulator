<?php

namespace Tests\Feature;

use App\Models\Account;
use App\Models\Card;
use App\Models\Transaction;
use Illuminate\Support\Str;
use Tests\Support\BankingTestCase;
use App\Models\AtmSession;

class WithdrawalTest extends BankingTestCase
{
    private const URL = '/api/v1/transactions/withdrawal';
    private const RECONCILIATION_URL = '/api/v1/transactions/withdrawal/reconcile';

    private function account(
        string $currency = 'USD'
    ): Account {
        $card = Card::query()
            ->where('card_number', self::PRIMARY_CARD)
            ->firstOrFail();

        return $card->accounts()
            ->where('currency', $currency)
            ->firstOrFail();
    }

    private function payload(
        Account $account,
        string $amount,
        ?string $key = null
    ): array {
        return [
            'account_id' => $account->id,
            'amount' => $amount,
            'idempotency_key' => $key ?? (string) Str::uuid(),
        ];
    }

    public function test_withdrawal_requires_authentication(): void
    {
        $this->postJson(
            self::URL,
            $this->payload($this->account(), '100.00')
        )->assertUnauthorized();

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_usd_withdrawal_is_completed(): void
    {
        $token = $this->loginToken();

        $account = $this->account('USD');

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '100.00')
        )
            ->assertCreated()
            ->assertJsonPath('success', true)
            ->assertJsonPath('code', 'WITHDRAWAL_SUCCESS')
            ->assertJsonPath('data.type', 'WITHDRAWAL')
            ->assertJsonPath('data.status', 'COMPLETED')
            ->assertJsonPath('data.currency', 'USD')
            ->assertJsonPath('data.amount', '100.00')
            ->assertJsonPath('data.fee', '0.00')
            ->assertJsonPath('data.balance_before', '2500.00')
            ->assertJsonPath('data.balance_after', '2400.00')
            ->assertJsonPath('data.terminal_code', 'ATM-001');

        $this->assertSame(
            '2400.00',
            $account->fresh()->balance
        );

        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_cdf_withdrawal_is_completed(): void
    {
        $token = $this->loginToken();

        $account = $this->account('CDF');

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '50000.00')
        )
            ->assertCreated()
            ->assertJsonPath('data.currency', 'CDF')
            ->assertJsonPath('data.amount', '50000.00')
            ->assertJsonPath('data.balance_before', '5000000.00')
            ->assertJsonPath('data.balance_after', '4950000.00');

        $this->assertSame(
            '4950000.00',
            $account->fresh()->balance
        );

        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_insufficient_balance_is_rejected(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $account->balance = '50.00';

        $account->save();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '100.00')
        )
            ->assertStatus(409)
            ->assertJsonPath('code', 'INSUFFICIENT_BALANCE');

        $this->assertSame(
            '50.00',
            $account->fresh()->balance
        );

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_exact_balance_can_be_withdrawn(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $account->balance = '100.00';

        $account->save();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '100.00')
        )
            ->assertCreated()
            ->assertJsonPath('data.balance_after', '0.00');

        $this->assertSame(
            '0.00',
            $account->fresh()->balance
        );
    }

    public function test_amount_below_minimum_is_rejected(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '5.00')
        )
            ->assertUnprocessable()
            ->assertJsonPath('code', 'INVALID_WITHDRAWAL_AMOUNT');

        $this->assertSame(
            '2500.00',
            $account->fresh()->balance
        );

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_amount_above_maximum_is_rejected(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '1010.00')
        )
            ->assertUnprocessable()
            ->assertJsonPath('code', 'INVALID_WITHDRAWAL_AMOUNT');

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_invalid_usd_denomination_is_rejected(): void
    {
        $token = $this->loginToken();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($this->account(), '25.00')
        )
            ->assertUnprocessable()
            ->assertJsonPath('code', 'INVALID_WITHDRAWAL_AMOUNT');

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_invalid_cdf_denomination_is_rejected(): void
    {
        $token = $this->loginToken();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($this->account('CDF'), '12500.00')
        )
            ->assertUnprocessable()
            ->assertJsonPath('code', 'INVALID_WITHDRAWAL_AMOUNT');

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_negative_amount_is_rejected(): void
    {
        $token = $this->loginToken();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($this->account(), '-100.00')
        )
            ->assertUnprocessable()
            ->assertJsonPath('code', 'VALIDATION_ERROR');

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_zero_amount_is_rejected(): void
    {
        $token = $this->loginToken();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($this->account(), '0.00')
        )
            ->assertUnprocessable()
            ->assertJsonPath('code', 'INVALID_WITHDRAWAL_AMOUNT');

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_invalid_decimal_precision_is_rejected(): void
    {
        $token = $this->loginToken();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($this->account(), '100.001')
        )->assertUnprocessable();

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_inactive_account_is_rejected(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $account->update([
            'status' => 'INACTIVE',
        ]);

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '100.00')
        )
            ->assertStatus(409)
            ->assertJsonPath('code', 'ACCOUNT_INACTIVE');

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_foreign_account_is_rejected(): void
    {
        $token = $this->loginToken();

        $foreignAccount = Account::query()
            ->where(
                'customer_id',
                '!=',
                $this->account()->customer_id
            )
            ->firstOrFail();

        $initialBalance = $foreignAccount->balance;

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($foreignAccount, '100.00')
        )
            ->assertNotFound()
            ->assertJsonPath('code', 'ACCOUNT_NOT_FOUND');

        $this->assertSame(
            $initialBalance,
            $foreignAccount->fresh()->balance
        );

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_unlinked_account_is_rejected(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $card = Card::query()
            ->where('card_number', self::PRIMARY_CARD)
            ->firstOrFail();

        $card->accounts()->detach($account->id);

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '100.00')
        )
            ->assertNotFound()
            ->assertJsonPath('code', 'ACCOUNT_NOT_FOUND');

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_duplicate_request_does_not_debit_twice(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $payload = $this->payload($account, '100.00');

        $first = $this->bankingPost(
            self::URL,
            $token,
            $payload
        )->assertCreated();

        $second = $this->bankingPost(
            self::URL,
            $token,
            $payload
        )->assertOk();

        $this->assertSame(
            $first->json('data.reference'),
            $second->json('data.reference')
        );

        $this->assertSame(
            '2400.00',
            $account->fresh()->balance
        );

        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_reused_key_with_different_amount_is_rejected(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $key = (string) Str::uuid();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '100.00', $key)
        )->assertCreated();

        $this->bankingPost(
            self::URL,
            $token,
            $this->payload($account, '200.00', $key)
        )
            ->assertStatus(409)
            ->assertJsonPath('code', 'IDEMPOTENCY_CONFLICT');

        $this->assertSame(
            '2400.00',
            $account->fresh()->balance
        );

        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_missing_idempotency_key_is_rejected(): void
    {
        $token = $this->loginToken();

        $payload = $this->payload(
            $this->account(),
            '100.00'
        );

        unset($payload['idempotency_key']);

        $this->bankingPost(
            self::URL,
            $token,
            $payload
        )->assertUnprocessable();

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_transaction_contains_banking_references(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        $payload = $this->payload($account, '100.00');

        $response = $this->bankingPost(
            self::URL,
            $token,
            $payload
        )->assertCreated();

        $transaction = Transaction::query()
            ->where('reference', $response->json('data.reference'))
            ->firstOrFail();

        $this->assertSame(
            $account->id,
            $transaction->account_id
        );

        $this->assertSame(
            self::PRIMARY_CARD,
            $transaction->card->card_number
        );

        $this->assertSame(
            'ATM-001',
            $transaction->atm->terminal_code
        );

        $this->assertSame(
            $transaction->card_id,
            $transaction->atmSession->card_id
        );

        $this->assertSame(
            $payload['idempotency_key'],
            $transaction->idempotency_key
        );

        $this->assertTrue($transaction->isCompleted());
    }

    public function test_balance_update_is_rolled_back_if_transaction_creation_fails(): void
    {
        $token = $this->loginToken();

        $account = $this->account();

        Transaction::creating(function () {
            throw new \RuntimeException(
                'Simulated transaction persistence failure.'
            );
        });

        try {
            $this->bankingPost(
                self::URL,
                $token,
                $this->payload($account, '100.00')
            )->assertStatus(500);

            $this->assertSame(
                '2500.00',
                $account->fresh()->balance
            );

            $this->assertDatabaseCount('transactions', 0);

        } finally {
            Transaction::flushEventListeners();
        }
    }

    private function latestSession(): AtmSession
	{
	    $card = Card::query()
		->where('card_number', self::PRIMARY_CARD)
		->firstOrFail();

	    return AtmSession::query()
		->where('card_id', $card->id)
		->latest('id')
		->firstOrFail();
	}

	private function reconciliationPayload(
	    AtmSession $session,
	    array $withdrawal
	): array {
	    return [
		...$withdrawal,
		'original_session_uuid' => $session->session_uuid,
	    ];
	}

	public function test_reconciliation_requires_authentication(): void
	{
	    $payload = [
		...$this->payload($this->account(), '100.00'),
		'original_session_uuid' => (string) Str::uuid(),
	    ];

	    $this->postJson(
		self::RECONCILIATION_URL,
		$payload
	    )->assertUnauthorized();

	    $this->assertDatabaseCount('transactions', 0);
	}

	public function test_reconciliation_rejects_invalid_session_uuid(): void
	{
	    $token = $this->loginToken();

	    $payload = [
		...$this->payload($this->account(), '100.00'),
		'original_session_uuid' => 'invalid-uuid',
	    ];

	    $this->bankingPost(
		self::RECONCILIATION_URL,
		$token,
		$payload
	    )->assertUnprocessable();

	    $this->assertDatabaseCount('transactions', 0);
	}

	public function test_completed_withdrawal_can_be_reconciled_after_new_login(): void
	{
	    $originalToken = $this->loginToken();

	    $originalSession = $this->latestSession();

	    $account = $this->account();

	    $initialBalance = $account->balance;

	    $withdrawal = $this->payload(
		$account,
		'100.00'
	    );

	    $first = $this->bankingPost(
		self::URL,
		$originalToken,
		$withdrawal
	    )->assertCreated();

	    $reference = $first->json('data.reference');

	    $newToken = $this->loginToken();

	    $this->assertFalse(
		$originalSession->fresh()->isActive()
	    );

	    $reconciliation = $this->reconciliationPayload(
		$originalSession,
		$withdrawal
	    );

	    for ($attempt = 0; $attempt < 2; $attempt++) {

		$this->bankingPost(
		    self::RECONCILIATION_URL,
		    $newToken,
		    $reconciliation
		)
		    ->assertOk()
		    ->assertJsonPath(
		        'code',
		        'WITHDRAWAL_RECONCILED'
		    )
		    ->assertJsonPath(
		        'data.status',
		        'COMPLETED'
		    )
		    ->assertJsonPath(
		        'data.transaction.reference',
		        $reference
		    )
		    ->assertJsonPath(
		        'data.transaction.amount',
		        '100.00'
		    );
	    }

	    $this->assertDatabaseCount('transactions', 1);

	    $this->assertSame(
		bcsub($initialBalance, '100.00', 2),
		$account->fresh()->balance
	    );
	}

	public function test_unexecuted_withdrawal_can_be_reconciled_after_new_login(): void
	{
	    $originalToken = $this->loginToken();

	    $originalSession = $this->latestSession();

	    $account = $this->account();

	    $initialBalance = $account->balance;

	    $withdrawal = $this->payload(
		$account,
		'100.00'
	    );

	    $newToken = $this->loginToken();

	    $this->assertFalse(
		$originalSession->fresh()->isActive()
	    );

	    $this->bankingPost(
		self::RECONCILIATION_URL,
		$newToken,
		$this->reconciliationPayload(
		    $originalSession,
		    $withdrawal
		)
	    )
		->assertOk()
		->assertJsonPath(
		    'data.status',
		    'NOT_EXECUTED'
		)
		->assertJsonPath(
		    'data.transaction',
		    null
		);

	    /*
	     * A delayed withdrawal using the old token
	     * must not execute after reconciliation.
	     */

	    $this->bankingPost(
		self::URL,
		$originalToken,
		$withdrawal
	    )->assertUnauthorized();

	    $this->assertDatabaseCount('transactions', 0);

	    $this->assertSame(
		$initialBalance,
		$account->fresh()->balance
	    );
	}

	public function test_missing_withdrawal_remains_unresolved_while_session_is_active(): void
	{
	    $token = $this->loginToken();

	    $session = $this->latestSession();

	    $account = $this->account();

	    $initialBalance = $account->balance;

	    $this->assertTrue(
		$session->isActive()
	    );

	    $withdrawal = $this->payload(
		$account,
		'100.00'
	    );

	    $this->bankingPost(
		self::RECONCILIATION_URL,
		$token,
		$this->reconciliationPayload(
		    $session,
		    $withdrawal
		)
	    )
		->assertOk()
		->assertJsonPath(
		    'data.status',
		    'UNRESOLVED'
		)
		->assertJsonPath(
		    'data.transaction',
		    null
		);

	    $this->assertDatabaseCount('transactions', 0);

	    $this->assertSame(
		$initialBalance,
		$account->fresh()->balance
	    );
	}

	public function test_foreign_card_session_cannot_be_reconciled(): void
	{
	    $token = $this->loginToken();

	    $session = $this->latestSession();

	    $account = $this->account();

	    $foreignCard = Card::query()
		->where(
		    'customer_id',
		    '!=',
		    $account->customer_id
		)
		->firstOrFail();

	    $foreignSession = $session->replicate();

	    $foreignSession->session_uuid =
		(string) Str::uuid();

	    $foreignSession->card_id =
		$foreignCard->id;

	    $foreignSession->personal_access_token_id =
		null;

	    $foreignSession->status = 'COMPLETED';

	    $foreignSession->ended_at = now();

	    $foreignSession->save();

	    $withdrawal = $this->payload(
		$account,
		'100.00'
	    );

	    $this->bankingPost(
		self::RECONCILIATION_URL,
		$token,
		$this->reconciliationPayload(
		    $foreignSession,
		    $withdrawal
		)
	    )
		->assertNotFound()
		->assertJsonPath(
		    'code',
		    'TRANSACTION_NOT_FOUND'
		);

	    $this->assertDatabaseCount('transactions', 0);
	}

	public function test_foreign_account_cannot_be_reconciled(): void
	{
	    $token = $this->loginToken();

	    $session = $this->latestSession();

	    $foreignAccount = Account::query()
		->where(
		    'customer_id',
		    '!=',
		    $this->account()->customer_id
		)
		->firstOrFail();

	    $initialBalance = $foreignAccount->balance;

	    $withdrawal = $this->payload(
		$foreignAccount,
		'100.00'
	    );

	    $this->bankingPost(
		self::RECONCILIATION_URL,
		$token,
		$this->reconciliationPayload(
		    $session,
		    $withdrawal
		)
	    )
		->assertNotFound()
		->assertJsonPath(
		    'code',
		    'ACCOUNT_NOT_FOUND'
		);

	    $this->assertDatabaseCount('transactions', 0);

	    $this->assertSame(
		$initialBalance,
		$foreignAccount->fresh()->balance
	    );
	}

	public function test_reconciliation_rejects_modified_withdrawal_amount(): void
	{
	    $originalToken = $this->loginToken();

	    $originalSession = $this->latestSession();

	    $account = $this->account();

	    $initialBalance = $account->balance;

	    $withdrawal = $this->payload(
		$account,
		'100.00'
	    );

	    $this->bankingPost(
		self::URL,
		$originalToken,
		$withdrawal
	    )->assertCreated();

	    $newToken = $this->loginToken();

	    $withdrawal['amount'] = '200.00';

	    $this->bankingPost(
		self::RECONCILIATION_URL,
		$newToken,
		$this->reconciliationPayload(
		    $originalSession,
		    $withdrawal
		)
	    )
		->assertStatus(409)
		->assertJsonPath(
		    'code',
		    'IDEMPOTENCY_CONFLICT'
		);

	    $this->assertDatabaseCount('transactions', 1);

	    $this->assertSame(
		bcsub($initialBalance, '100.00', 2),
		$account->fresh()->balance
	    );
	}


}
