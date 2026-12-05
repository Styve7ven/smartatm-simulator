<?php

namespace Tests\Unit;

use App\Enums\CardStatus;
use App\Enums\CustomerStatus;
use App\Models\Card;
use App\Models\Customer;
use Illuminate\Support\Carbon;
use Illuminate\Foundation\Testing\TestCase;

class CardTest extends TestCase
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

    private function makeCard(): Card
    {
        $customer = new Customer();

        $customer->forceFill([
            'first_name' => 'Demo',
            'last_name' => 'Customer',
            'status' => CustomerStatus::ACTIVE,
        ]);

        $card = new Card();

        $card->forceFill([
            'card_number' => '9999000000000001',
            'cardholder_name' => 'DEMO CUSTOMER',
            'status' => CardStatus::ACTIVE,
            'expires_at' => '2029-12-31',
        ]);

        $card->setRelation(
            'customer',
            $customer
        );

        return $card;
    }

    public function test_active_card_is_recognized(): void
    {
        $this->assertTrue(
            $this->makeCard()->isActive()
        );
    }

    public function test_blocked_card_is_recognized(): void
    {
        $card = $this->makeCard();

        $card->status = CardStatus::BLOCKED;

        $this->assertTrue($card->isBlocked());

        $this->assertFalse($card->isActive());
    }

    public function test_expired_card_is_recognized(): void
    {
        $card = $this->makeCard();

        $card->expires_at = '2025-12-31';

        $this->assertTrue(
            $card->isExpired()
        );
    }

    public function test_card_is_valid_until_end_of_expiration_day(): void
    {
        $card = $this->makeCard();

        $card->expires_at = '2026-12-05';

        $this->assertFalse(
            $card->isExpired()
        );
    }

    public function test_valid_card_can_authenticate(): void
    {
        $this->assertTrue(
            $this->makeCard()->canAuthenticate()
        );
    }

    public function test_blocked_card_cannot_authenticate(): void
    {
        $card = $this->makeCard();

        $card->status = CardStatus::BLOCKED;

        $this->assertFalse(
            $card->canAuthenticate()
        );
    }

    public function test_expired_card_cannot_authenticate(): void
    {
        $card = $this->makeCard();

        $card->expires_at = '2025-12-31';

        $this->assertFalse(
            $card->canAuthenticate()
        );
    }

    public function test_inactive_customer_cannot_authenticate(): void
    {
        $card = $this->makeCard();

        $card->customer->status =
            CustomerStatus::INACTIVE;

        $this->assertFalse(
            $card->canAuthenticate()
        );
    }

    public function test_card_number_is_masked(): void
    {
        $this->assertSame(
            '**** **** **** 0001',
            $this->makeCard()->maskedCardNumber()
        );
    }

    public function test_pin_hash_is_not_mass_assignable(): void
    {
        $this->assertFalse(
            (new Card())->isFillable('pin_hash')
        );
    }
}
