<?php

namespace Tests\Unit;

use App\Enums\AtmSessionStatus;
use App\Models\AtmSession;
use Illuminate\Support\Carbon;
use Illuminate\Foundation\Testing\TestCase;

class AtmSessionTest extends TestCase
{
    protected function setUp(): void
    {
        parent::setUp();

        Carbon::setTestNow(
            Carbon::parse('2026-12-05 12:00:00')
        );
    }

    protected function tearDown(): void
    {
        Carbon::setTestNow();

        parent::tearDown();
    }

    private function makeSession(): AtmSession
    {
        $session = new AtmSession();

        $session->forceFill([
            'session_uuid' =>
                '00000000-0000-4000-8000-000000000001',

            'personal_access_token_id' => 1,

            'status' => AtmSessionStatus::ACTIVE,

            'started_at' =>
                Carbon::now(),

            'expires_at' =>
                Carbon::now()->addMinutes(10),

            'last_activity_at' =>
                Carbon::now(),

            'ended_at' => null,
        ]);

        return $session;
    }

    public function test_new_session_is_active(): void
    {
        $this->assertTrue(
            $this->makeSession()->isActive()
        );
    }

    public function test_new_session_has_not_expired(): void
    {
        $this->assertFalse(
            $this->makeSession()->isExpired()
        );
    }

    public function test_session_expires_after_lifetime(): void
    {
        $session = $this->makeSession();

        Carbon::setTestNow(
            Carbon::now()->addSeconds(601)
        );

        $this->assertTrue(
            $session->isExpired()
        );

        $this->assertFalse(
            $session->isActive()
        );
    }

    public function test_session_times_out_after_inactivity(): void
    {
        $session = $this->makeSession();

        Carbon::setTestNow(
            Carbon::now()->addSeconds(121)
        );

        $this->assertTrue(
            $session->hasTimedOut(120)
        );
    }

    public function test_recent_activity_prevents_timeout(): void
    {
        $session = $this->makeSession();

        Carbon::setTestNow(
            Carbon::now()->addSeconds(119)
        );

        $this->assertFalse(
            $session->hasTimedOut(120)
        );
    }

    public function test_timeout_occurs_at_exact_idle_limit(): void
    {
        $session = $this->makeSession();

        Carbon::setTestNow(
            Carbon::now()->addSeconds(120)
        );

        $this->assertTrue(
            $session->hasTimedOut(120)
        );
    }

    public function test_completed_session_is_not_active(): void
    {
        $session = $this->makeSession();

        $session->status =
            AtmSessionStatus::COMPLETED;

        $session->ended_at = Carbon::now();

        $this->assertFalse(
            $session->isActive()
        );
    }

    public function test_session_without_token_is_not_active(): void
    {
        $session = $this->makeSession();

        $session->personal_access_token_id = null;

        $this->assertFalse(
            $session->isActive()
        );
    }

    public function test_remaining_session_seconds(): void
    {
        $session = $this->makeSession();

        Carbon::setTestNow(
            Carbon::now()->addSeconds(60)
        );

        $this->assertSame(
            540,
            $session->remainingSeconds()
        );
    }

    public function test_remaining_seconds_never_become_negative(): void
    {
        $session = $this->makeSession();

        Carbon::setTestNow(
            Carbon::now()->addMinutes(15)
        );

        $this->assertSame(
            0,
            $session->remainingSeconds()
        );
    }
}
