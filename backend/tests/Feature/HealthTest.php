<?php

namespace Tests\Feature;

use Tests\TestCase;

class HealthTest extends TestCase
{
    public function test_api_is_online(): void
    {
        $response = $this->getJson(
            '/api/v1/health'
        );

        $response
            ->assertOk()
            ->assertJson([
                'application' => 'SmartATM API',
                'version' => '1.0.0',
                'status' => 'online',
                'database' => 'connected',
            ]);
    }

    public function test_health_response_contains_timestamp(): void
    {
        $this->getJson('/api/v1/health')
            ->assertOk()
            ->assertJsonStructure([
                'application',
                'version',
                'status',
                'database',
                'timestamp',
            ]);
    }
}
