<?php

namespace Tests\Feature;

use App\Enums\AtmStatus;
use App\Enums\CardStatus;
use App\Models\Atm;
use App\Models\AtmSession;
use App\Models\Card;
use Tests\Support\BankingTestCase;

class SessionCleanupTest extends BankingTestCase
{
    private const COMMAND =
        'smartatm:sessions:cleanup';

    private function createSession(): AtmSession
    {
        $this->loginToken();

        return AtmSession::query()
            ->firstOrFail();
    }

    public function test_expired_session_is_closed(): void
    {
        $session = $this->createSession();

        $this->travel(601)->seconds();

        $this->artisan(self::COMMAND)
            ->assertSuccessful();

        $session->refresh();

        $this->assertSame(
            'EXPIRED',
            $session->status->value
        );

        $this->assertSame(
            'SESSION_EXPIRED',
            $session->end_reason->value
        );

        $this->assertNotNull(
            $session->ended_at
        );

        $this->assertNull(
            $session->personal_access_token_id
        );

        $this->assertDatabaseCount(
            'personal_access_tokens',
            0
        );

        $this->travelBack();
    }

    public function test_inactive_session_is_closed(): void
    {
        $session = $this->createSession();

        $this->travel(121)->seconds();

        $this->artisan(self::COMMAND)
            ->assertSuccessful();

        $session->refresh();

        $this->assertSame(
            'EXPIRED',
            $session->status->value
        );

        $this->assertSame(
            'INACTIVITY_TIMEOUT',
            $session->end_reason->value
        );

        $this->assertNull(
            $session->personal_access_token_id
        );

        $this->assertDatabaseCount(
            'personal_access_tokens',
            0
        );

        $this->travelBack();
    }

    public function test_valid_session_is_preserved(): void
    {
        $session = $this->createSession();

        $this->travel(30)->seconds();

        $this->artisan(self::COMMAND)
            ->assertSuccessful();

        $session->refresh();

        $this->assertSame(
            'ACTIVE',
            $session->status->value
        );

        $this->assertNull(
            $session->ended_at
        );

        $this->assertNotNull(
            $session->personal_access_token_id
        );

        $this->assertDatabaseCount(
            'personal_access_tokens',
            1
        );

        $this->travelBack();
    }

    public function test_blocked_card_session_is_terminated(): void
    {
        $session = $this->createSession();

        Card::query()
            ->findOrFail($session->card_id)
            ->update([
                'status' => CardStatus::BLOCKED,
            ]);

        $this->artisan(self::COMMAND)
            ->assertSuccessful();

        $session->refresh();

        $this->assertSame(
            'TERMINATED',
            $session->status->value
        );

        $this->assertSame(
            'SECURITY_VIOLATION',
            $session->end_reason->value
        );

        $this->assertDatabaseCount(
            'personal_access_tokens',
            0
        );
    }

    public function test_unavailable_atm_session_is_terminated(): void
    {
        $session = $this->createSession();

        Atm::query()
            ->findOrFail($session->atm_id)
            ->update([
                'status' => AtmStatus::MAINTENANCE,
            ]);

        $this->artisan(self::COMMAND)
            ->assertSuccessful();

        $session->refresh();

        $this->assertSame(
            'TERMINATED',
            $session->status->value
        );

        $this->assertSame(
            'SYSTEM_ERROR',
            $session->end_reason->value
        );

        $this->assertDatabaseCount(
            'personal_access_tokens',
            0
        );
    }

    public function test_completed_session_is_not_modified(): void
    {
        $token = $this->loginToken();

        $this->bankingPost(
            '/api/v1/auth/logout',
            $token
        )->assertOk();

        $session = AtmSession::firstOrFail();

        $originalEndedAt =
            $session->ended_at->toISOString();

        $this->travel(601)->seconds();

        $this->artisan(self::COMMAND)
            ->assertSuccessful();

        $session->refresh();

        $this->assertSame(
            'COMPLETED',
            $session->status->value
        );

        $this->assertSame(
            'USER_LOGOUT',
            $session->end_reason->value
        );

        $this->assertSame(
            $originalEndedAt,
            $session->ended_at->toISOString()
        );

        $this->travelBack();
    }

    public function test_cleanup_is_idempotent(): void
    {
        $session = $this->createSession();

        $this->travel(121)->seconds();

        $this->artisan(self::COMMAND)
            ->assertSuccessful();

        $session->refresh();

        $originalEndedAt =
            $session->ended_at->toISOString();

        $this->travel(60)->seconds();

        $this->artisan(self::COMMAND)
            ->assertSuccessful();

        $session->refresh();

        $this->assertSame(
            'EXPIRED',
            $session->status->value
        );

        $this->assertSame(
            'INACTIVITY_TIMEOUT',
            $session->end_reason->value
        );

        $this->assertSame(
            $originalEndedAt,
            $session->ended_at->toISOString()
        );

        $this->assertDatabaseCount(
            'atm_sessions',
            1
        );

        $this->assertDatabaseCount(
            'personal_access_tokens',
            0
        );

        $this->travelBack();
    }

    public function test_cleanup_succeeds_without_sessions(): void
    {
        $this->assertDatabaseCount(
            'atm_sessions',
            0
        );

        $this->artisan(self::COMMAND)
            ->expectsOutput(
                'SmartATM session cleanup completed.'
            )
            ->assertSuccessful();
    }
}
