<?php

namespace Tests\Unit;

use App\Enums\AccountStatus;
use App\Models\Account;
use Illuminate\Foundation\Testing\TestCase;

class AccountTest extends TestCase
{
    private function makeAccount(
        string $balance = '2500.00'
    ): Account {
        $account = new Account();

        $account->forceFill([
            'account_number' => '100000000001',
            'account_type' => 'CURRENT',
            'currency' => 'USD',
            'balance' => $balance,
            'status' => 'ACTIVE',
        ]);

        return $account;
    }

    public function test_active_account_is_recognized(): void
    {
        $account = $this->makeAccount();

        $this->assertTrue(
            $account->isActive()
        );
    }

    public function test_inactive_account_is_recognized(): void
    {
        $account = $this->makeAccount();

        $account->status = AccountStatus::INACTIVE;

        $this->assertFalse(
            $account->isActive()
        );
    }

    public function test_sufficient_balance(): void
    {
        $account = $this->makeAccount();

        $this->assertTrue(
            $account->hasSufficientBalance('500.00')
        );
    }

    public function test_exact_balance_is_sufficient(): void
    {
        $account = $this->makeAccount();

        $this->assertTrue(
            $account->hasSufficientBalance('2500.00')
        );
    }

    public function test_insufficient_balance(): void
    {
        $account = $this->makeAccount();

        $this->assertFalse(
            $account->hasSufficientBalance('2500.01')
        );
    }

    public function test_zero_amount_is_rejected(): void
    {
        $account = $this->makeAccount();

        $this->assertFalse(
            $account->hasSufficientBalance('0.00')
        );
    }

    public function test_negative_amount_is_rejected(): void
    {
        $account = $this->makeAccount();

        $this->assertFalse(
            $account->hasSufficientBalance('-100.00')
        );
    }

    public function test_account_number_is_masked(): void
    {
        $account = $this->makeAccount();

        $this->assertSame(
            '****0001',
            $account->maskedAccountNumber()
        );
    }

    public function test_balance_is_not_mass_assignable(): void
    {
        $account = new Account();

        $this->assertFalse(
            $account->isFillable('balance')
        );
    }
}
