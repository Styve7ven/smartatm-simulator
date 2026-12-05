<?php

namespace Tests\Support;

use Database\Seeders\DatabaseSeeder;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Testing\TestResponse;
use Tests\TestCase;

abstract class BankingTestCase extends TestCase
{
    use RefreshDatabase;

    protected const LOGIN_URL = '/api/v1/auth/login';

    protected const PRIMARY_CARD = '9999000000000001';

    protected const SECONDARY_CARD = '9999000000000002';

    protected const BLOCKED_CARD = '9999000000000003';

    protected const EXPIRED_CARD = '9999000000000004';

    protected function setUp(): void
    {
        parent::setUp();

        $this->seed(DatabaseSeeder::class);
    }

    protected function login(
        string $cardNumber = self::PRIMARY_CARD,
        string $pin = '1234',
        string $terminalCode = 'ATM-001'
    ): TestResponse {
        return $this->postJson(self::LOGIN_URL, [
            'card_number' => $cardNumber,
            'pin' => $pin,
            'terminal_code' => $terminalCode,
        ]);
    }

    protected function loginToken(
        string $cardNumber = self::PRIMARY_CARD,
        string $pin = '1234'
    ): string {
        $response = $this->login($cardNumber, $pin);

        $response->assertOk()
            ->assertJsonPath(
                'code',
                'AUTHENTICATION_SUCCESS'
            );

        return $response->json('data.token');
    }

    protected function resetAuthGuard(): void
    {
        $this->app['auth']->forgetGuards();
    }

    protected function bankingGet(
        string $uri,
        string $token
    ): TestResponse {
        $this->resetAuthGuard();

        return $this->getJson($uri, [
            'Authorization' => 'Bearer ' . $token,
        ]);
    }

    protected function bankingPost(
        string $uri,
        string $token,
        array $data = []
    ): TestResponse {
        $this->resetAuthGuard();

        return $this->postJson($uri, $data, [
            'Authorization' => 'Bearer ' . $token,
        ]);
    }
}
