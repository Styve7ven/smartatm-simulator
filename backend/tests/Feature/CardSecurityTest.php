<?php

namespace Tests\Feature;

use App\Models\Card;
use Illuminate\Support\Facades\Hash;
use Tests\Support\BankingTestCase;

class CardSecurityTest extends BankingTestCase
{
    private function primaryCard(): Card
    {
        return Card::query()
            ->where('card_number', self::PRIMARY_CARD)
            ->firstOrFail();
    }

    public function test_pin_is_stored_as_a_hash(): void
    {
        $card = $this->primaryCard();

        $this->assertNotSame('1234', $card->pin_hash);
        $this->assertTrue(Hash::check('1234', $card->pin_hash));
    }

    public function test_invalid_pin_increments_attempts(): void
    {
        $this->login(self::PRIMARY_CARD, '0000')
            ->assertUnauthorized()
            ->assertJsonPath('code', 'INVALID_CREDENTIALS');

        $this->assertSame(
            1,
            $this->primaryCard()->failed_pin_attempts
        );
    }

    public function test_three_invalid_attempts_block_card(): void
    {
        for ($i = 0; $i < 2; $i++) {
            $this->login(self::PRIMARY_CARD, '0000')
                ->assertUnauthorized();
        }

        $this->login(self::PRIMARY_CARD, '0000')
            ->assertForbidden()
            ->assertJsonPath('code', 'CARD_BLOCKED');

        $card = $this->primaryCard();

        $this->assertSame('BLOCKED', $card->status->value);
        $this->assertSame(3, $card->failed_pin_attempts);
        $this->assertNotNull($card->blocked_at);
    }

    public function test_successful_login_resets_failed_attempts(): void
    {
        $this->login(self::PRIMARY_CARD, '0000')
            ->assertUnauthorized();

        $this->login()->assertOk();

        $this->assertSame(
            0,
            $this->primaryCard()->failed_pin_attempts
        );
    }

    public function test_blocked_card_rejects_correct_pin(): void
    {
        for ($i = 0; $i < 3; $i++) {
            $this->login(self::PRIMARY_CARD, '0000');
        }

        $this->login()
            ->assertForbidden()
            ->assertJsonPath('code', 'CARD_BLOCKED');
    }

    public function test_blocking_card_revokes_active_sessions(): void
    {
        $token = $this->loginToken();

        for ($i = 0; $i < 3; $i++) {
            $this->login(self::PRIMARY_CARD, '0000');
        }

        $this->assertDatabaseHas('atm_sessions', [
            'status' => 'TERMINATED',
            'end_reason' => 'SECURITY_VIOLATION',
            'personal_access_token_id' => null,
        ]);

        $this->assertDatabaseCount(
            'personal_access_tokens',
            0
        );

        $this->bankingGet('/api/v1/accounts', $token)
            ->assertUnauthorized();
    }

    public function test_card_serialization_hides_sensitive_fields(): void
    {
        $card = $this->primaryCard()->toArray();

        $this->assertArrayNotHasKey('pin_hash', $card);
        $this->assertArrayNotHasKey('card_number', $card);
    }
}
