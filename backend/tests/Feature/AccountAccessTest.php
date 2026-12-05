<?php

namespace Tests\Feature;

use App\Models\Account;
use App\Models\Card;
use Tests\Support\BankingTestCase;

class AccountAccessTest extends BankingTestCase
{
    public function test_customer_can_retrieve_both_currency_accounts(): void
    {
        $token = $this->loginToken();

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertOk()
            ->assertJsonPath('code', 'ACCOUNTS_RETRIEVED')
            ->assertJsonCount(2, 'data')
            ->assertJsonPath('data.0.currency', 'USD')
            ->assertJsonPath('data.0.balance', '2500.00')
            ->assertJsonPath('data.1.currency', 'CDF')
            ->assertJsonPath('data.1.balance', '5000000.00');
    }

    public function test_default_account_is_returned_first(): void
    {
        $token = $this->loginToken();

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertOk()
            ->assertJsonPath('data.0.is_default', true)
            ->assertJsonPath('data.1.is_default', false);
    }

    public function test_second_customer_has_different_accounts(): void
    {
        $token = $this->loginToken(
            self::SECONDARY_CARD,
            '5678'
        );

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertOk()
            ->assertJsonCount(2, 'data')
            ->assertJsonPath('data.0.balance', '850.00')
            ->assertJsonPath('data.1.balance', '1500000.00');
    }

    public function test_inactive_accounts_are_not_returned(): void
    {
        $token = $this->loginToken();

        $card = Card::where(
            'card_number',
            self::PRIMARY_CARD
        )->firstOrFail();

        $account = $card->accounts()
            ->where('currency', 'CDF')
            ->firstOrFail();

        $account->update(['status' => 'INACTIVE']);

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertOk()
            ->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.currency', 'USD');
    }

    public function test_foreign_customer_account_is_never_returned(): void
    {
        $card = Card::where(
            'card_number',
            self::PRIMARY_CARD
        )->firstOrFail();

        $foreignAccount = Account::query()
            ->where('customer_id', '!=', $card->customer_id)
            ->firstOrFail();

        // Simulate an inconsistent card-account association.
        $card->accounts()->attach(
            $foreignAccount->id,
            ['is_default' => false]
        );

        $token = $this->loginToken();

        $response = $this->bankingGet(
            '/api/v1/accounts',
            $token
        );

        $response->assertOk()
            ->assertJsonCount(2, 'data');

        $returnedIds = array_column(
            $response->json('data'),
            'id'
        );

        $this->assertNotContains(
            $foreignAccount->id,
            $returnedIds
        );
    }
}
