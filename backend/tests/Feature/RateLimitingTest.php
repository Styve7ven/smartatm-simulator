<?php

namespace Tests\Feature;

use Tests\Support\BankingTestCase;

class RateLimitingTest extends BankingTestCase
{
    private function attemptLogin(
        string $cardNumber,
        string $ip
    ) {
        return $this->call(
            'POST',
            self::LOGIN_URL,
            [],
            [],
            [],
            [
                'REMOTE_ADDR' => $ip,
                'HTTP_ACCEPT' => 'application/json',
                'CONTENT_TYPE' => 'application/json',
            ],
            json_encode([
                'card_number' => $cardNumber,
                'pin' => '1234',
                'terminal_code' => 'ATM-001',
            ], JSON_THROW_ON_ERROR)
        );
    }

    public function test_login_requests_are_rate_limited(): void
    {
        for ($i = 0; $i < 10; $i++) {
            $this->login('9999000000009999')
                ->assertUnauthorized();
        }

        $this->login('9999000000009999')
            ->assertStatus(429)
            ->assertJsonPath('code', 'TOO_MANY_REQUESTS')
            ->assertHeader('Retry-After');
    }

    public function test_ip_limit_applies_across_different_cards(): void
    {
        for ($i = 0; $i < 10; $i++) {
            $cardNumber = sprintf('99998888%08d', $i);

            $this->attemptLogin(
                $cardNumber,
                '192.0.2.10'
            )->assertUnauthorized();
        }

        $this->attemptLogin(
            '9999888800000099',
            '192.0.2.10'
        )->assertStatus(429);
    }

    public function test_card_limit_applies_across_different_ips(): void
    {
        for ($i = 1; $i <= 10; $i++) {
            $this->attemptLogin(
                '9999000000009999',
                '192.0.2.' . $i
            )->assertUnauthorized();
        }

        $this->attemptLogin(
            '9999000000009999',
            '192.0.2.50'
        )->assertStatus(429);
    }

    public function test_rate_limit_expires_after_decay_period(): void
    {
        for ($i = 0; $i < 10; $i++) {
            $this->login('9999000000009999')
                ->assertUnauthorized();
        }

        $this->login('9999000000009999')
            ->assertStatus(429);

        $this->travel(61)->seconds();

        $this->login('9999000000009999')
            ->assertUnauthorized();

        $this->travelBack();
    }
}
