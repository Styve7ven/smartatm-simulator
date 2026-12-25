<?php

namespace Tests\Feature;

use App\Enums\AccountStatus;
use App\Models\Account;
use App\Models\AtmSession;
use App\Models\Card;
use App\Models\Transaction;
use Illuminate\Support\Facades\Event;
use Illuminate\Support\Str;
use RuntimeException;
use Tests\Support\BankingTestCase;

class DepositTest extends BankingTestCase
{
    private const URL = '/api/v1/transactions/deposit';
    private const WITHDRAWAL_URL = '/api/v1/transactions/withdrawal';
    private const HISTORY_URL = '/api/v1/transactions';

    private function depositCard(): Card
    {
        return Card::query()
            ->where('card_number', self::PRIMARY_CARD)
            ->firstOrFail();
    }

    private function depositAccount(string $currency = 'USD'): Account
    {
        return $this->depositCard()->accounts()
            ->where('currency', $currency)
            ->firstOrFail();
    }

    private function depositPayload(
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

    public function test_deposit_requires_authentication(): void
    {
        $account = $this->depositAccount();
        $before = $account->balance;

        $this->postJson(self::URL, $this->depositPayload($account, '100.00'))
            ->assertUnauthorized();

        $this->assertSame($before, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_usd_deposit_credits_the_account_and_returns_transaction(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();

        $response = $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($account, '100.00')
        )
            ->assertCreated()
            ->assertJsonPath('success', true)
            ->assertJsonPath('code', 'DEPOSIT_SUCCESS')
            ->assertJsonPath('data.type', 'DEPOSIT')
            ->assertJsonPath('data.status', 'COMPLETED')
            ->assertJsonPath('data.currency', 'USD')
            ->assertJsonPath('data.amount', '100.00')
            ->assertJsonPath('data.fee', '0.00')
            ->assertJsonPath('data.balance_before', '2500.00')
            ->assertJsonPath('data.balance_after', '2600.00')
            ->assertJsonPath('data.masked_account_number', $account->maskedAccountNumber())
            ->assertJsonPath('data.terminal_code', 'ATM-001');

        $this->assertTrue(
            $response->baseResponse->headers->hasCacheControlDirective('no-store')
        );
        $this->assertSame('2600.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);

        $this->assertDatabaseHas('transactions', [
            'reference' => $response->json('data.reference'),
            'account_id' => $account->id,
            'card_id' => $this->depositCard()->id,
            'type' => 'DEPOSIT',
            'status' => 'COMPLETED',
        ]);
    }

    public function test_cdf_deposit_credits_the_correct_currency_account(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount('CDF');
        $usd = $this->depositAccount('USD');

        $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($account, '50000.00')
        )
            ->assertCreated()
            ->assertJsonPath('data.currency', 'CDF')
            ->assertJsonPath('data.amount', '50000.00')
            ->assertJsonPath('data.balance_before', '5000000.00')
            ->assertJsonPath('data.balance_after', '5050000.00');

        $this->assertSame('5050000.00', $account->fresh()->balance);
        $this->assertSame('2500.00', $usd->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_deposit_can_credit_an_account_with_zero_balance(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();
        $account->balance = '0.00';
        $account->save();

        $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($account, '10.00')
        )
            ->assertCreated()
            ->assertJsonPath('data.balance_before', '0.00')
            ->assertJsonPath('data.balance_after', '10.00');

        $this->assertSame('10.00', $account->fresh()->balance);
    }

    public function test_deposit_accepts_minimum_and_maximum_for_both_currencies(): void
    {
        $token = $this->loginToken();

        foreach ([
            ['USD', '10.00', '1000.00'],
            ['CDF', '5000.00', '1000000.00'],
        ] as [$currency, $minimum, $maximum]) {
            $account = $this->depositAccount($currency);
            $before = $account->balance;

            foreach ([$minimum, $maximum] as $amount) {
                $this->bankingPost(
                    self::URL,
                    $token,
                    $this->depositPayload($account, $amount)
                )->assertCreated();
            }

            $expected = bcadd(bcadd($before, $minimum, 2), $maximum, 2);

            $this->assertSame($expected, $account->fresh()->balance);
        }

        $this->assertDatabaseCount('transactions', 4);
    }

    public function test_deposit_rejects_amount_below_minimum(): void
    {
        $token = $this->loginToken();

        foreach ([['USD', '5.00'], ['CDF', '1000.00']] as [$currency, $amount]) {
            $account = $this->depositAccount($currency);

            $this->bankingPost(
                self::URL,
                $token,
                $this->depositPayload($account, $amount)
            )
                ->assertUnprocessable()
                ->assertJsonPath('code', 'INVALID_DEPOSIT_AMOUNT');

            $this->assertSame($account->balance, $account->fresh()->balance);
        }

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_rejects_amount_above_maximum(): void
    {
        $token = $this->loginToken();

        foreach ([['USD', '1010.00'], ['CDF', '1005000.00']] as [$currency, $amount]) {
            $account = $this->depositAccount($currency);

            $this->bankingPost(
                self::URL,
                $token,
                $this->depositPayload($account, $amount)
            )
                ->assertUnprocessable()
                ->assertJsonPath('code', 'INVALID_DEPOSIT_AMOUNT');

            $this->assertSame($account->balance, $account->fresh()->balance);
        }

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_rejects_invalid_denominations(): void
    {
        $token = $this->loginToken();

        foreach ([['USD', '15.00'], ['CDF', '7500.00']] as [$currency, $amount]) {
            $account = $this->depositAccount($currency);

            $this->bankingPost(
                self::URL,
                $token,
                $this->depositPayload($account, $amount)
            )
                ->assertUnprocessable()
                ->assertJsonPath('code', 'INVALID_DEPOSIT_AMOUNT');

            $this->assertSame($account->balance, $account->fresh()->balance);
        }

        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_rejects_zero_amount(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();

        $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($account, '0.00')
        )
            ->assertUnprocessable()
            ->assertJsonPath('code', 'INVALID_DEPOSIT_AMOUNT');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_rejects_malformed_amounts_and_excess_precision(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();

        foreach (['-100.00', '100.001', '1e2', 100] as $invalid) {
            $payload = $this->depositPayload($account, '100.00');
            $payload['amount'] = $invalid;

            $this->bankingPost(self::URL, $token, $payload)
                ->assertUnprocessable()
                ->assertJsonPath('code', 'VALIDATION_ERROR');
        }

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_requires_valid_idempotency_key(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();

        $payload = $this->depositPayload($account, '100.00');
        unset($payload['idempotency_key']);

        $this->bankingPost(self::URL, $token, $payload)
            ->assertUnprocessable()
            ->assertJsonPath('code', 'VALIDATION_ERROR');

        $payload['idempotency_key'] = 'not-a-uuid';

        $this->bankingPost(self::URL, $token, $payload)
            ->assertUnprocessable()
            ->assertJsonPath('code', 'VALIDATION_ERROR');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_rejects_inactive_account(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount('CDF');

        $inactiveStatus = collect(AccountStatus::cases())
            ->first(fn (AccountStatus $status) => $status !== AccountStatus::ACTIVE);

        $this->assertNotNull($inactiveStatus);
        $account->status = $inactiveStatus;
        $account->save();

        $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($account, '50000.00')
        )
            ->assertStatus(409)
            ->assertJsonPath('code', 'ACCOUNT_INACTIVE');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_rejects_foreign_account(): void
    {
        $token = $this->loginToken();

        $foreign = Account::query()
            ->where('customer_id', '!=', $this->depositCard()->customer_id)
            ->firstOrFail();

        $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($foreign, '100.00')
        )
            ->assertNotFound()
            ->assertJsonPath('code', 'ACCOUNT_NOT_FOUND');

        $this->assertSame($foreign->balance, $foreign->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_rejects_account_not_linked_to_card(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount('CDF');

        $this->depositCard()->accounts()->detach($account->id);

        $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($account, '50000.00')
        )
            ->assertNotFound()
            ->assertJsonPath('code', 'ACCOUNT_NOT_FOUND');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_duplicate_deposit_returns_same_reference_without_double_credit(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();
        $payload = $this->depositPayload($account, '100.00');

        $first = $this->bankingPost(self::URL, $token, $payload)
            ->assertCreated();

        $payload['idempotency_key'] = strtoupper($payload['idempotency_key']);

        $this->bankingPost(self::URL, $token, $payload)
            ->assertOk()
            ->assertJsonPath('code', 'DEPOSIT_SUCCESS')
            ->assertJsonPath('data.reference', $first->json('data.reference'))
            ->assertJsonPath('data.balance_after', '2600.00');

        $this->assertSame('2600.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_deposit_reused_key_rejects_changed_amount_or_account(): void
    {
        $token = $this->loginToken();
        $usd = $this->depositAccount('USD');
        $cdf = $this->depositAccount('CDF');
        $payload = $this->depositPayload($usd, '100.00');

        $this->bankingPost(self::URL, $token, $payload)->assertCreated();

        $this->bankingPost(self::URL, $token, [
            ...$payload,
            'amount' => '200.00',
        ])
            ->assertStatus(409)
            ->assertJsonPath('code', 'IDEMPOTENCY_CONFLICT');

        $this->bankingPost(self::URL, $token, [
            ...$payload,
            'account_id' => $cdf->id,
            'amount' => '50000.00',
        ])
            ->assertStatus(409)
            ->assertJsonPath('code', 'IDEMPOTENCY_CONFLICT');

        $this->assertSame('2600.00', $usd->fresh()->balance);
        $this->assertSame('5000000.00', $cdf->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_withdrawal_idempotency_key_cannot_be_reused_for_deposit(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();
        $payload = $this->depositPayload($account, '100.00');

        $this->bankingPost(self::WITHDRAWAL_URL, $token, $payload)
            ->assertCreated();

        $this->bankingPost(self::URL, $token, $payload)
            ->assertStatus(409)
            ->assertJsonPath('code', 'IDEMPOTENCY_CONFLICT');

        $this->assertSame('2400.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_deposit_cannot_be_replayed_from_a_new_session(): void
    {
        $originalToken = $this->loginToken();
        $account = $this->depositAccount();
        $payload = $this->depositPayload($account, '100.00');

        $this->bankingPost(self::URL, $originalToken, $payload)->assertCreated();

        $newToken = $this->loginToken();

        $this->bankingPost(self::URL, $newToken, $payload)
            ->assertStatus(409)
            ->assertJsonPath('code', 'IDEMPOTENCY_CONFLICT');

        $this->assertSame('2600.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }

    public function test_deposit_rolls_back_credit_if_transaction_creation_fails(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();
        $before = $account->balance;

        $event = 'eloquent.creating: ' . Transaction::class;

        Event::listen($event, function () {
            throw new RuntimeException('Simulated transaction insertion failure.');
        });

        try {
            $this->bankingPost(
                self::URL,
                $token,
                $this->depositPayload($account, '100.00')
            )->assertStatus(500);
        } finally {
            Event::forget($event);
        }

        $this->assertSame($before, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_history_includes_deposit_and_withdrawal_without_additional_credit(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();

        $withdrawal = $this->bankingPost(
            self::WITHDRAWAL_URL,
            $token,
            $this->depositPayload($account, '100.00')
        )->assertCreated();

        $deposit = $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($account, '150.00')
        )->assertCreated();

        $this->bankingGet(self::HISTORY_URL, $token)
            ->assertOk()
            ->assertJsonCount(2, 'data')
            ->assertJsonPath('data.0.type', 'DEPOSIT')
            ->assertJsonPath('data.0.reference', $deposit->json('data.reference'))
            ->assertJsonPath('data.1.type', 'WITHDRAWAL')
            ->assertJsonPath('data.1.reference', $withdrawal->json('data.reference'));

        $this->assertSame('2550.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 2);
    }

    public function test_deposit_rejects_idle_expired_session(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();

        $session = AtmSession::query()
            ->where('card_id', $this->depositCard()->id)
            ->orderByDesc('id')
            ->firstOrFail();

        $session->last_activity_at = now()->subSeconds(
            (int) config('smartatm.security.idle_timeout_seconds', 120) + 5
        );
        $session->save();

        $this->bankingPost(
            self::URL,
            $token,
            $this->depositPayload($account, '100.00')
        )
            ->assertUnauthorized()
            ->assertJsonPath('code', 'SESSION_TIMEOUT');

        $this->assertSame($account->balance, $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 0);
    }

    public function test_deposit_ignores_client_supplied_financial_metadata(): void
    {
        $token = $this->loginToken();
        $account = $this->depositAccount();

        $this->bankingPost(self::URL, $token, [
            ...$this->depositPayload($account, '100.00'),
            'fee' => '-5000.00',
            'balance_after' => '99999999.00',
            'currency' => 'CDF',
            'type' => 'WITHDRAWAL',
            'status' => 'PENDING',
        ])
            ->assertCreated()
            ->assertJsonPath('data.type', 'DEPOSIT')
            ->assertJsonPath('data.status', 'COMPLETED')
            ->assertJsonPath('data.currency', 'USD')
            ->assertJsonPath('data.fee', '0.00')
            ->assertJsonPath('data.balance_after', '2600.00');

        $this->assertSame('2600.00', $account->fresh()->balance);
        $this->assertDatabaseCount('transactions', 1);
    }
}
