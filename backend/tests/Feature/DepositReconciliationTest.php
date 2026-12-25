<?php

namespace Tests\Feature;

use App\Models\Account;
use App\Models\AtmSession;
use App\Models\Card;
use Illuminate\Support\Str;
use Tests\Support\BankingTestCase;

class DepositReconciliationTest extends BankingTestCase
{
    private const DEPOSIT_URL = '/api/v1/transactions/deposit';
    private const WITHDRAWAL_URL = '/api/v1/transactions/withdrawal';
    private const URL = '/api/v1/transactions/deposit/reconcile';

    private function card(): Card
    {
        return Card::query()
            ->where('card_number', self::PRIMARY_CARD)
            ->firstOrFail();
    }

    private function account(string $currency = 'USD'): Account
    {
        return $this->card()->accounts()
            ->where('currency', $currency)
            ->firstOrFail();
    }

    private function latestSession(): AtmSession
    {
        return AtmSession::query()
            ->where('card_id', $this->card()->id)
            ->orderByDesc('id')
            ->firstOrFail();
    }

    private function payload(Account $account, string $amount = '100.00'): array
    {
        return [
            'account_id' => $account->id,
            'amount' => $amount,
            'idempotency_key' => (string) Str::uuid(),
        ];
    }

    private function reconciliation(AtmSession $session, array $deposit): array
    {
        return [
            ...$deposit,
            'original_session_uuid' => $session->session_uuid,
        ];
    }

    public function test_reconciliation_requires_authentication(): void
    {
        $account = $this->account();
        $before = $account->balance;

        $this->postJson(self::URL, [
            ...$this->payload($account),
            'original_session_uuid' => (string) Str::uuid(),
        ])->assertUnauthorized();

        $this->assertSame($before, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_reconciliation_rejects_invalid_session_uuid(): void
    {
        $token = $this->loginToken();
        $account = $this->account();

        $this->bankingPost(self::URL, $token, [
            ...$this->payload($account),
            'original_session_uuid' => 'invalid-uuid',
        ])->assertUnprocessable();

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_completed_usd_deposit_is_reconciled_after_new_login(): void
    {
        $originalToken = $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account();
        $deposit = $this->payload($account);

        $original = $this->bankingPost(
            self::DEPOSIT_URL, $originalToken, $deposit
        )->assertCreated();

        $newToken = $this->loginToken();
        $request = $this->reconciliation($session, $deposit);

        // Multiple status checks must never create another credit.
        for ($i = 0; $i < 2; $i++) {
            $response = $this->bankingPost(self::URL, $newToken, $request)
                ->assertOk()
                ->assertJsonPath('success', true)
                ->assertJsonPath('code', 'DEPOSIT_RECONCILED')
                ->assertJsonPath('data.status', 'COMPLETED')
                ->assertJsonPath('data.transaction.reference', $original->json('data.reference'))
                ->assertJsonPath('data.transaction.type', 'DEPOSIT')
                ->assertJsonPath('data.transaction.status', 'COMPLETED')
                ->assertJsonPath('data.transaction.amount', '100.00')
                ->assertJsonPath('data.transaction.balance_after', '2600.00');

            $this->assertTrue(
                $response->baseResponse->headers->hasCacheControlDirective('no-store')
            );
        }

        $this->assertSame('2600.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_completed_cdf_deposit_is_reconciled_without_crediting_usd(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account('CDF');
        $usd = $this->account('USD');
        $deposit = $this->payload($account, '50000.00');

        $original = $this->bankingPost(self::DEPOSIT_URL, $token, $deposit)
            ->assertCreated();

        $this->bankingPost(
            self::URL, $this->loginToken(), $this->reconciliation($session, $deposit)
        )
            ->assertOk()
            ->assertJsonPath('data.status', 'COMPLETED')
            ->assertJsonPath('data.transaction.currency', 'CDF')
            ->assertJsonPath('data.transaction.reference', $original->json('data.reference'));

        $this->assertSame('5050000.00', $account->fresh()->balance);
        $this->assertSame('2500.00', $usd->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_unexecuted_deposit_is_reconciled_after_new_login(): void
    {
        $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account();
        $deposit = $this->payload($account);

        $this->bankingPost(
            self::URL, $this->loginToken(), $this->reconciliation($session, $deposit)
        )
            ->assertOk()
            ->assertJsonPath('code', 'DEPOSIT_RECONCILED')
            ->assertJsonPath('data.status', 'NOT_EXECUTED')
            ->assertJsonPath('data.transaction', null);

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_missing_deposit_remains_unresolved_while_session_is_active(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account();
        $deposit = $this->payload($account);
        $request = $this->reconciliation($session, $deposit);

        $this->bankingPost(self::URL, $token, $request)
            ->assertOk()
            ->assertJsonPath('data.status', 'UNRESOLVED')
            ->assertJsonPath('data.transaction', null);

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);

        // A delayed original request can still complete in the active session.
        $original = $this->bankingPost(self::DEPOSIT_URL, $token, $deposit)
            ->assertCreated();

        $this->bankingPost(self::URL, $token, $request)
            ->assertOk()
            ->assertJsonPath('data.status', 'COMPLETED')
            ->assertJsonPath('data.transaction.reference', $original->json('data.reference'));

        $this->assertSame('2600.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_unknown_session_is_not_reported_as_not_executed(): void
    {
        $token = $this->loginToken();
        $account = $this->account();

        $this->bankingPost(self::URL, $token, [
            ...$this->payload($account),
            'original_session_uuid' => (string) Str::uuid(),
        ])
            ->assertNotFound()
            ->assertJsonPath('code', 'TRANSACTION_NOT_FOUND');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_foreign_card_session_cannot_be_reconciled(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account();

        $foreignCard = Card::query()
            ->where('customer_id', '!=', $account->customer_id)
            ->firstOrFail();

        $foreignSession = $session->replicate();
        $foreignSession->session_uuid = (string) Str::uuid();
        $foreignSession->card_id = $foreignCard->id;
        $foreignSession->personal_access_token_id = null;
        $foreignSession->status = 'COMPLETED';
        $foreignSession->ended_at = now();
        $foreignSession->save();

        $this->bankingPost(
            self::URL, $token,
            $this->reconciliation($foreignSession, $this->payload($account))
        )
            ->assertNotFound()
            ->assertJsonPath('code', 'TRANSACTION_NOT_FOUND');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_foreign_account_cannot_be_reconciled(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $foreign = Account::query()
            ->where('customer_id', '!=', $this->card()->customer_id)
            ->firstOrFail();

        $this->bankingPost(
            self::URL, $token,
            $this->reconciliation($session, $this->payload($foreign))
        )
            ->assertNotFound()
            ->assertJsonPath('code', 'ACCOUNT_NOT_FOUND');

        $this->assertSame($foreign->balance, $foreign->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_unlinked_account_cannot_be_reconciled(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account('CDF');

        $this->card()->accounts()->detach($account->id);

        $this->bankingPost(
            self::URL, $token,
            $this->reconciliation($session, $this->payload($account, '50000.00'))
        )
            ->assertNotFound()
            ->assertJsonPath('code', 'ACCOUNT_NOT_FOUND');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_reconciliation_rejects_modified_deposit_amount(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account();
        $deposit = $this->payload($account);

        $this->bankingPost(self::DEPOSIT_URL, $token, $deposit)->assertCreated();
        $deposit['amount'] = '200.00';

        $this->bankingPost(
            self::URL, $this->loginToken(), $this->reconciliation($session, $deposit)
        )
            ->assertStatus(409)
            ->assertJsonPath('code', 'IDEMPOTENCY_CONFLICT');

        $this->assertSame('2600.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_reconciliation_rejects_modified_account(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $usd = $this->account('USD');
        $cdf = $this->account('CDF');
        $deposit = $this->payload($usd);

        $this->bankingPost(self::DEPOSIT_URL, $token, $deposit)->assertCreated();
        $deposit['account_id'] = $cdf->id;

        $this->bankingPost(
            self::URL, $this->loginToken(), $this->reconciliation($session, $deposit)
        )
            ->assertStatus(409)
            ->assertJsonPath('code', 'IDEMPOTENCY_CONFLICT');

        $this->assertSame('2600.00', $usd->fresh()->balance);
        $this->assertSame('5000000.00', $cdf->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_reconciliation_rejects_a_withdrawal_idempotency_key(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account();
        $payload = $this->payload($account);

        $this->bankingPost(self::WITHDRAWAL_URL, $token, $payload)->assertCreated();

        $this->bankingPost(self::URL, $token, $this->reconciliation($session, $payload))
            ->assertStatus(409)
            ->assertJsonPath('code', 'IDEMPOTENCY_CONFLICT');

        $this->assertSame('2400.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_reconciliation_rejects_idle_expired_authenticated_session(): void
    {
        $token = $this->loginToken();
        $session = $this->latestSession();
        $account = $this->account();

        $session->last_activity_at = now()->subSeconds(
            (int) config('smartatm.security.idle_timeout_seconds', 120) + 5
        );
        $session->save();

        $this->bankingPost(
            self::URL, $token, $this->reconciliation($session, $this->payload($account))
        )
            ->assertUnauthorized()
            ->assertJsonPath('code', 'SESSION_TIMEOUT');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }
}
