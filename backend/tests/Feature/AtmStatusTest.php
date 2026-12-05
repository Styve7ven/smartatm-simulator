<?php

namespace Tests\Feature;

use Database\Seeders\AtmSeeder;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class AtmStatusTest extends TestCase
{
    use RefreshDatabase;

    protected function setUp(): void
    {
        parent::setUp();

        $this->seed(AtmSeeder::class);
    }

    public function test_active_terminal_is_operational(): void
    {
        $this->getJson(
            '/api/v1/atm/status?terminal_code=ATM-001'
        )
            ->assertOk()
            ->assertJsonPath('success', true)
            ->assertJsonPath('code', 'ATM_STATUS_RETRIEVED')
            ->assertJsonPath('data.code', 'ATM-001')
            ->assertJsonPath('data.status', 'ACTIVE')
            ->assertJsonPath('data.operational', true)
            ->assertJsonPath(
                'data.supported_currencies',
                ['USD', 'CDF']
            );
    }

    public function test_second_terminal_is_operational(): void
    {
        $this->getJson(
            '/api/v1/atm/status?terminal_code=ATM-002'
        )
            ->assertOk()
            ->assertJsonPath('data.status', 'ACTIVE')
            ->assertJsonPath('data.operational', true);
    }

    public function test_maintenance_terminal_is_not_operational(): void
    {
        $this->getJson(
            '/api/v1/atm/status?terminal_code=ATM-003'
        )
            ->assertOk()
            ->assertJsonPath('data.status', 'MAINTENANCE')
            ->assertJsonPath('data.operational', false);
    }

    public function test_out_of_service_terminal_is_not_operational(): void
    {
        $this->getJson(
            '/api/v1/atm/status?terminal_code=ATM-004'
        )
            ->assertOk()
            ->assertJsonPath('data.status', 'OUT_OF_SERVICE')
            ->assertJsonPath('data.operational', false);
    }

    public function test_unknown_terminal_returns_not_found(): void
    {
        $this->getJson(
            '/api/v1/atm/status?terminal_code=ATM-999'
        )
            ->assertNotFound()
            ->assertJsonPath('success', false)
            ->assertJsonPath('code', 'ATM_NOT_FOUND');
    }

    public function test_invalid_terminal_code_is_rejected(): void
    {
        $this->getJson(
            '/api/v1/atm/status?terminal_code=INVALID'
        )
            ->assertUnprocessable()
            ->assertJsonPath('code', 'VALIDATION_ERROR')
            ->assertJsonValidationErrors([
                'terminal_code',
            ]);
    }

    public function test_default_terminal_is_used(): void
    {
        $this->getJson('/api/v1/atm/status')
            ->assertOk()
            ->assertJsonPath('data.code', 'ATM-001');
    }
}
