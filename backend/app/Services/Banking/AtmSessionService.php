<?php

namespace App\Services\Banking;

use App\Enums\AtmSessionStatus;
use App\Enums\SessionEndReason;
use App\Models\Atm;
use App\Models\AtmSession;
use App\Models\Card;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

class AtmSessionService
{
    /**
     * Create a new banking session and its access token.
     */
    public function createSession(
        Card $card,
        Atm $atm
    ): array {
        return DB::transaction(function () use ($card, $atm) {

            $card = Card::query()
                ->lockForUpdate()
                ->findOrFail($card->id);

            $startedAt = now();

            $expiresAt = $startedAt->copy()->addMinutes(
                (int) config(
                    'smartatm.security.session_lifetime_minutes',
                    10
                )
            );

            $sessionUuid = (string) Str::uuid();

            $newToken = $card->createToken(
                'smartatm-' . $sessionUuid,
                ['atm:access'],
                $expiresAt
            );

            $session = AtmSession::create([
                'session_uuid' => $sessionUuid,
                'card_id' => $card->id,
                'atm_id' => $atm->id,
                'personal_access_token_id' =>
                    $newToken->accessToken->id,
                'status' => AtmSessionStatus::ACTIVE,
                'started_at' => $startedAt,
                'expires_at' => $expiresAt,
                'last_activity_at' => $startedAt,
            ]);

            return [
                'session' => $session,
                'access_token' => $newToken->plainTextToken,
                'token_type' => 'Bearer',
            ];
        });
    }

    /**
     * Close a session and revoke its associated token.
     */
    public function terminateSession(
        AtmSession $session,
        SessionEndReason $reason = SessionEndReason::USER_LOGOUT
    ): void {
        DB::transaction(function () use ($session, $reason) {

            $lockedSession = AtmSession::query()
                ->lockForUpdate()
                ->findOrFail($session->id);

            if (
                $lockedSession->status
                    !== AtmSessionStatus::ACTIVE
            ) {
                return;
            }

            $status = match ($reason) {
                SessionEndReason::USER_LOGOUT,
                SessionEndReason::CARD_EJECTED
                    => AtmSessionStatus::COMPLETED,

                SessionEndReason::SESSION_EXPIRED,
                SessionEndReason::INACTIVITY_TIMEOUT
                    => AtmSessionStatus::EXPIRED,

                default
                    => AtmSessionStatus::TERMINATED,
            };

            $lockedSession->update([
                'status' => $status,
                'ended_at' => now(),
                'end_reason' => $reason,
            ]);

            $lockedSession->token()->delete();
        });
    }

    /**
     * Terminate every active session associated with a card.
     */
    public function terminateCardSessions(
        Card $card,
        SessionEndReason $reason =
            SessionEndReason::SECURITY_VIOLATION
    ): void {
        DB::transaction(function () use ($card, $reason) {

            Card::query()
                ->lockForUpdate()
                ->findOrFail($card->id);

            $sessions = $card->sessions()
                ->where(
                    'status',
                    AtmSessionStatus::ACTIVE->value
                )
                ->orderBy('id')
                ->lockForUpdate()
                ->get();

            foreach ($sessions as $session) {
                $this->terminateSession(
                    $session,
                    $reason
                );
            }
        });
    }

    /**
     * Determine why a session is no longer usable.
     */
    public function getInvalidationReason(
        AtmSession $session
    ): ?SessionEndReason {
        if ($session->isExpired()) {
            return SessionEndReason::SESSION_EXPIRED;
        }

        if ($session->hasTimedOut(
            (int) config(
                'smartatm.security.idle_timeout_seconds',
                120
            )
        )) {
            return SessionEndReason::INACTIVITY_TIMEOUT;
        }

        if (!$session->isActive()) {
            return SessionEndReason::SECURITY_VIOLATION;
        }

        if ($session->card?->canAuthenticate() !== true) {
            return SessionEndReason::SECURITY_VIOLATION;
        }

        if ($session->atm?->isOperational() !== true) {
            return SessionEndReason::SYSTEM_ERROR;
        }

        return null;
    }
}
