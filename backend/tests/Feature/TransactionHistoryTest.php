<?php

namespace Tests\Feature;

use App\Enums\AccountStatus;
use App\Enums\TransactionStatus;
use App\Enums\TransactionType;
use App\Models\Account;
use App\Models\AtmSession;
use App\Models\Card;
use App\Models\Transaction;
use DateTimeInterface;
use Illuminate\Support\Str;
use Illuminate\Testing\TestResponse;
use Tests\Support\BankingTestCase;

class TransactionHistoryTest extends BankingTestCase
{
    private const HISTORY_URL = '/api/v1/transactions';
    private const WITHDRAWAL_URL = '/api/v1/transactions/withdrawal';

    private function historyCard(): Card
    {
        return Card::query()
            ->where('card_number', self::PRIMARY_CARD)
            ->firstOrFail();
    }

    private function historyAccount(string $currency = 'USD'): Account
    {
        return $this->historyCard()->accounts()
            ->where('currency', $currency)
            ->firstOrFail();
    }

    private function historySession(): AtmSession
    {
        return AtmSession::query()
            ->where('card_id', $this->historyCard()->id)
            ->orderByDesc('id')
            ->firstOrFail();
    }

    private function getHistory(string $token, string $query = ''): TestResponse
    {
        // Do not reuse an authenticated guard from an earlier test request.
        $this->app['auth']->forgetGuards();

        return $this->getJson(self::HISTORY_URL . $query, [
            'Authorization' => 'Bearer ' . $token,
        ]);
    }

    private function withdrawForHistory(
        string $token,
        Account $account,
        string $amount
    ): TestResponse {
        return $this->bankingPost(self::WITHDRAWAL_URL, $token, [
            'account_id' => $account->id,
            'amount' => $amount,
            'idempotency_key' => (string) Str::uuid(),
        ])->assertCreated();
    }

    /**
     * Insert a historical fixture directly for query/access tests.
     * No actual withdrawal or account balance update is performed here.
     */
    private function historyFixture(
        Account $account,
        AtmSession $session,
        ?DateTimeInterface $createdAt = null
    ): Transaction {
        $amount = $account->currency->value === 'USD' ? '10.00' : '5000.00';

        $transaction = Transaction::query()->create([
            'reference' => 'TXN-TEST-' . strtoupper(Str::random(20)),
            'idempotency_key' => (string) Str::uuid(),
            'account_id' => $account->id,
            'card_id' => $session->card_id,
            'atm_id' => $session->atm_id,
            'atm_session_id' => $session->id,
            'type' => TransactionType::WITHDRAWAL,
            'currency' => $account->currency,
            'amount' => $amount,
            'fee' => '0.00',
            'balance_before' => '100000.00',
            'balance_after' => bcsub('100000.00', $amount, 2),
            'status' => TransactionStatus::COMPLETED,
        ]);

        if ($createdAt !== null) {
            $transaction->created_at = $createdAt;
            $transaction->save();
        }

        return $transaction;
    }

    public function test_history_requires_authentication(): void
    {
        $this->getJson(self::HISTORY_URL)->assertUnauthorized();
    }

    public function test_empty_history_returns_a_non_cached_empty_list(): void
    {
        $token = $this->loginToken();

        $response = $this->getHistory($token)
            ->assertOk()
            ->assertJsonPath('success', true)
            ->assertJsonPath('code', 'TRANSACTIONS_RETRIEVED')
            ->assertJsonPath('data', [])
            ->assertJsonCount(0, 'data');

        $this->assertTrue(
            $response->baseResponse->headers->hasCacheControlDirective('no-store')
        );

        $this->assertTrue(
            $response->baseResponse->headers->hasCacheControlDirective('private')
        );

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_history_returns_real_usd_and_cdf_withdrawals_without_mutations(): void
    {
        $token = $this->loginToken();
        $usd = $this->historyAccount('USD');
        $cdf = $this->historyAccount('CDF');

        $usdReference = $this->withdrawForHistory($token, $usd, '100.00')
            ->json('data.reference');

        $cdfReference = $this->withdrawForHistory($token, $cdf, '50000.00')
            ->json('data.reference');

        $usdBalance = $usd->fresh()->balance;
        $cdfBalance = $cdf->fresh()->balance;

        $response = $this->getHistory($token)
            ->assertOk()
            ->assertJsonPath('success', true)
            ->assertJsonPath('code', 'TRANSACTIONS_RETRIEVED')
            ->assertJsonCount(2, 'data')
            ->assertJsonPath('data.0.reference', $cdfReference)
            ->assertJsonPath('data.0.currency', 'CDF')
            ->assertJsonPath('data.0.amount', '50000.00')
            ->assertJsonPath('data.1.reference', $usdReference)
            ->assertJsonPath('data.1.currency', 'USD')
            ->assertJsonPath('data.1.amount', '100.00')
            ->assertJsonPath('data.1.status', 'COMPLETED')
            ->assertJsonPath('data.1.type', 'WITHDRAWAL')
            ->assertJsonPath('data.1.masked_account_number', $usd->maskedAccountNumber());

        foreach ($response->json('data') as $row) {
            $this->assertArrayHasKey('account_id', $row);
            $this->assertArrayHasKey('fee', $row);
            $this->assertArrayHasKey('balance_before', $row);
            $this->assertArrayHasKey('balance_after', $row);
            $this->assertArrayHasKey('terminal_code', $row);
            $this->assertArrayHasKey('created_at', $row);

            foreach (['idempotency_key', 'card_id', 'atm_session_id', 'account_number'] as $key) {
                $this->assertArrayNotHasKey($key, $row);
            }
        }

        $this->assertSame(
            $response->json('data'),
            $this->getHistory($token)->assertOk()->json('data')
        );
        $this->assertSame($usdBalance, $usd->fresh()->balance);
        $this->assertSame($cdfBalance, $cdf->fresh()->balance);
        $this->assertDatabaseCount('transactions', 2);
    }

    public function test_history_includes_transactions_from_previous_sessions(): void
    {
        $firstToken = $this->loginToken();
        $reference = $this->withdrawForHistory(
            $firstToken,
            $this->historyAccount(),
            '100.00'
        )->json('data.reference');

        $previousSessionId = $this->historySession()->id;

        $secondToken = $this->loginToken();

        $this->assertNotSame($previousSessionId, $this->historySession()->id);

        $this->getHistory($secondToken)
            ->assertOk()
            ->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.reference', $reference);
    }

    public function test_history_excludes_foreign_customer_transactions_even_with_a_foreign_account_parameter(): void
    {
        $token = $this->loginToken();
        $session = $this->historySession();
        $own = $this->historyFixture($this->historyAccount(), $session);

        $foreignCard = Card::query()
            ->where('customer_id', '!=', $this->historyCard()->customer_id)
            ->whereHas('accounts')
            ->firstOrFail();

        $foreignAccount = $foreignCard->accounts()
            ->where('accounts.customer_id', $foreignCard->customer_id)
            ->firstOrFail();

        // Build a completed historical session for the other customer,
        // following the existing WithdrawalTest fixture pattern.
        $foreignSession = $session->replicate();
        $foreignSession->session_uuid = (string) Str::uuid();
        $foreignSession->card_id = $foreignCard->id;
        $foreignSession->personal_access_token_id = null;
        $foreignSession->status = 'COMPLETED';
        $foreignSession->ended_at = now();
        $foreignSession->save();

        $foreign = $this->historyFixture($foreignAccount, $foreignSession);

        $this->getHistory($token, '?account_id=' . $foreignAccount->id)
            ->assertOk()
            ->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.reference', $own->reference)
            ->assertJsonMissing(['reference' => $foreign->reference]);
    }

    public function test_history_excludes_an_account_no_longer_linked_to_the_card(): void
    {
        $token = $this->loginToken();
        $session = $this->historySession();

        $usd = $this->historyAccount('USD');
        $cdf = $this->historyAccount('CDF');
        $own = $this->historyFixture($usd, $session);
        $unlinked = $this->historyFixture($cdf, $session);

        $this->historyCard()->accounts()->detach($cdf->id);

        $this->getHistory($token)
            ->assertOk()
            ->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.reference', $own->reference)
            ->assertJsonMissing(['reference' => $unlinked->reference]);
    }

    public function test_history_excludes_inactive_accounts(): void
    {
        $token = $this->loginToken();
        $session = $this->historySession();

        $usd = $this->historyAccount('USD');
        $cdf = $this->historyAccount('CDF');
        $own = $this->historyFixture($usd, $session);
        $inactive = $this->historyFixture($cdf, $session);

        $inactiveStatus = collect(AccountStatus::cases())
            ->first(fn (AccountStatus $status) => $status !== AccountStatus::ACTIVE);

        $this->assertNotNull($inactiveStatus);
        $cdf->status = $inactiveStatus;
        $cdf->save();

        $this->getHistory($token)
            ->assertOk()
            ->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.reference', $own->reference)
            ->assertJsonMissing(['reference' => $inactive->reference]);
    }

    public function test_history_orders_by_date_then_id_descending(): void
    {
        $token = $this->loginToken();
        $session = $this->historySession();
        $account = $this->historyAccount();
        $sameDate = now()->subMinutes(5);

        $first = $this->historyFixture($account, $session, $sameDate);
        $second = $this->historyFixture($account, $session, $sameDate);
        $older = $this->historyFixture($account, $session, now()->subDays(1));

        $this->getHistory($token)
            ->assertOk()
            ->assertJsonCount(3, 'data')
            ->assertJsonPath('data.0.reference', $second->reference)
            ->assertJsonPath('data.1.reference', $first->reference)
            ->assertJsonPath('data.2.reference', $older->reference);
    }

    public function test_history_is_limited_to_twenty_latest_transactions(): void
    {
        $token = $this->loginToken();
        $session = $this->historySession();
        $account = $this->historyAccount();
        $sameDate = now()->subMinute();

        $references = [];
        for ($i = 0; $i < 25; $i++) {
            $references[] = $this->historyFixture(
                $account,
                $session,
                $sameDate
            )->reference;
        }

        $response = $this->getHistory($token, '?limit=1000')
            ->assertOk()
            ->assertJsonCount(20, 'data');

        $this->assertSame(
            array_slice(array_reverse($references), 0, 20),
            array_column($response->json('data'), 'reference')
        );

        $this->assertDatabaseCount('transactions', 25);
    }

    public function test_history_rejects_an_idle_expired_session(): void
    {
        $token = $this->loginToken();
        $session = $this->historySession();

        $this->historyFixture($this->historyAccount(), $session);

        $session->last_activity_at = now()->subSeconds(
            (int) config('smartatm.security.idle_timeout_seconds', 120) + 5
        );
        $session->save();

        $this->getHistory($token)
            ->assertUnauthorized()
            ->assertJsonPath('code', 'SESSION_TIMEOUT');
    }
}
