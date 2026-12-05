<?php

namespace Tests\Feature;

use App\Models\AtmSession;
use Tests\Support\BankingTestCase;

class SessionSecurityTest extends BankingTestCase
{
    public function test_protected_routes_require_authentication(): void
    {
        $this->getJson('/api/v1/auth/me')
            ->assertUnauthorized();

        $this->getJson('/api/v1/accounts')
            ->assertUnauthorized();

        $this->postJson('/api/v1/auth/logout')
            ->assertUnauthorized();
    }

    public function test_invalid_token_is_rejected(): void
    {
        $this->bankingGet(
            '/api/v1/accounts',
            'invalid-token'
        )
            ->assertUnauthorized()
            ->assertJsonPath('code', 'UNAUTHENTICATED');
    }

    public function test_authenticated_session_can_be_retrieved(): void
    {
        $token = $this->loginToken();

        $this->bankingGet('/api/v1/auth/me', $token)
            ->assertOk()
            ->assertJsonPath('code', 'SESSION_RETRIEVED')
            ->assertJsonPath('data.session.status', 'ACTIVE')
            ->assertJsonMissingPath('data.token');
    }

    public function test_logout_revokes_token(): void
    {
        $token = $this->loginToken();

        $this->bankingPost('/api/v1/auth/logout', $token)
            ->assertOk()
            ->assertJsonPath('code', 'LOGOUT_SUCCESS');

        $this->assertDatabaseHas('atm_sessions', [
            'status' => 'COMPLETED',
            'end_reason' => 'USER_LOGOUT',
            'personal_access_token_id' => null,
        ]);

        $this->assertDatabaseCount(
            'personal_access_tokens',
            0
        );

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertUnauthorized();
    }

    public function test_new_login_replaces_previous_session(): void
    {
        $oldToken = $this->loginToken();
        $newToken = $this->loginToken();

        $this->assertNotSame($oldToken, $newToken);

        $this->assertDatabaseHas('atm_sessions', [
            'status' => 'TERMINATED',
            'end_reason' => 'SESSION_REPLACED',
        ]);

        $this->assertSame(
            1,
            AtmSession::where('status', 'ACTIVE')->count()
        );

        $this->assertDatabaseCount(
            'personal_access_tokens',
            1
        );

        $this->bankingGet('/api/v1/accounts', $oldToken)
            ->assertUnauthorized();

        $this->bankingGet('/api/v1/accounts', $newToken)
            ->assertOk();
    }

    public function test_inactive_session_expires(): void
    {
        $token = $this->loginToken();

        $this->travel(121)->seconds();

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertUnauthorized()
            ->assertJsonPath('code', 'SESSION_TIMEOUT');

        $this->assertDatabaseHas('atm_sessions', [
            'status' => 'EXPIRED',
            'end_reason' => 'INACTIVITY_TIMEOUT',
        ]);

        $this->assertDatabaseCount(
            'personal_access_tokens',
            0
        );

        $this->travelBack();
    }

    public function test_absolute_session_expiration_rejects_token(): void
    {
        $token = $this->loginToken();

        $this->travel(601)->seconds();

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertUnauthorized();

        $this->travelBack();
    }

    public function test_valid_request_refreshes_session_activity(): void
    {
        $token = $this->loginToken();

        $session = AtmSession::firstOrFail();

        $previousActivity = $session->last_activity_at;

        $this->travel(30)->seconds();

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertOk();

        $this->assertTrue(
            $session->fresh()
                ->last_activity_at
                ->greaterThan($previousActivity)
        );

        $this->travelBack();
    }
}
