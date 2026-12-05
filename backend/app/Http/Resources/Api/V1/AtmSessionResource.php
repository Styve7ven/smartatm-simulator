<?php

namespace App\Http\Resources\Api\V1;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class AtmSessionResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        $now = now();

        $idleTimeout = (int) config(
            'smartatm.security.idle_timeout_seconds',
            120
        );

        $lastActivity = $this->last_activity_at
            ?? $this->started_at;

        $idleExpiresAt = $lastActivity
            ->copy()
            ->addSeconds($idleTimeout);

        return [
            'uuid' => $this->session_uuid,

            'status' => $this->status->value,

            'started_at' =>
                $this->started_at->toIso8601String(),

            'expires_at' =>
                $this->expires_at->toIso8601String(),

            'expires_in' => max(
                0,
                $this->expires_at->getTimestamp()
                    - $now->getTimestamp()
            ),

            'idle_timeout' => $idleTimeout,

            'idle_expires_in' => max(
                0,
                $idleExpiresAt->getTimestamp()
                    - $now->getTimestamp()
            ),
        ];
    }
}
