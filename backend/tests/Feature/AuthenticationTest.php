<?php

namespace Tests\Feature;

use Tests\Support\BankingTestCase;

class AuthenticationTest extends BankingTestCase
{
    public function test_valid_credentials_authenticate(): void
    {
        $this->login()
            ->assertOk()
            ->assertJsonPath('success', true)
            ->assertJsonPath('code', 'AUTHENTICATION_SUCCESS')
            ->assertJsonPath('data.token_type', 'Bearer')
            ->assertJsonPath('data.session.status', 'ACTIVE')
            ->assertJsonPath('data.customer.customer_number', 'CUS-000001')
            ->assertJsonPath('data.card.masked_number', '**** **** **** 0001')
            ->assertJsonPath('data.terminal.code', 'ATM-001')
            ->assertJsonCount(2, 'data.accounts')
            ->assertJsonStructure([
                'data' => [
                    'token',
                    'token_type',
                    'session',
                    'customer',
                    'card',
                    'terminal',
                    'accounts',
                ],
            ]);

        $this->assertDatabaseCount('atm_sessions', 1);
        $this->assertDatabaseCount('personal_access_tokens', 1);
    }

    public function test_missing_credentials_are_rejected(): void
    {
        $this->postJson(self::LOGIN_URL, [])
            ->assertUnprocessable()
            ->assertJsonPath('code', 'VALIDATION_ERROR')
            ->assertJsonValidationErrors([
                'card_number',
                'pin',
                'terminal_code',
            ]);
    }

    public function test_unknown_card_is_rejected(): void
    {
        $this->login('9999000000009999')
            ->assertUnauthorized()
            ->assertJsonPath('code', 'INVALID_CREDENTIALS');

        $this->assertDatabaseCount('atm_sessions', 0);
    }

    public function test_blocked_card_is_rejected(): void
    {
        $this->login(self::BLOCKED_CARD, '4321')
            ->assertForbidden()
            ->assertJsonPath('code', 'CARD_BLOCKED');
    }

    public function test_expired_card_is_rejected(): void
    {
        $this->login(self::EXPIRED_CARD, '2468')
            ->assertForbidden()
            ->assertJsonPath('code', 'CARD_EXPIRED');
    }

    public function test_maintenance_terminal_rejects_login(): void
    {
        $this->login(
            self::PRIMARY_CARD,
            '1234',
            'ATM-003'
        )
            ->assertStatus(503)
            ->assertJsonPath('code', 'ATM_UNAVAILABLE');
    }

    public function test_out_of_service_terminal_rejects_login(): void
    {
        $this->login(
            self::PRIMARY_CARD,
            '1234',
            'ATM-004'
        )
            ->assertStatus(503)
            ->assertJsonPath('code', 'ATM_UNAVAILABLE');
    }

    public function test_unknown_terminal_rejects_login(): void
    {
        $this->login(
            self::PRIMARY_CARD,
            '1234',
            'ATM-999'
        )
            ->assertNotFound()
            ->assertJsonPath('code', 'ATM_NOT_FOUND');
    }

    public function test_formatted_card_number_is_accepted(): void
    {
        $this->login('9999-0000-0000-0001')
            ->assertOk()
            ->assertJsonPath('code', 'AUTHENTICATION_SUCCESS');
    }

    public function test_pin_must_be_a_four_digit_string(): void
    {
        $this->postJson(self::LOGIN_URL, [
            'card_number' => self::PRIMARY_CARD,
            'pin' => 1234,
            'terminal_code' => 'ATM-001',
        ])
            ->assertUnprocessable()
            ->assertJsonValidationErrors(['pin']);

        $this->login(self::PRIMARY_CARD, '12345')
            ->assertUnprocessable()
            ->assertJsonValidationErrors(['pin']);

        $this->login(self::PRIMARY_CARD, ' 1234 ')
            ->assertUnprocessable()
            ->assertJsonValidationErrors(['pin']);
    }
}
