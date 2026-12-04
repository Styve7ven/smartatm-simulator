<?php

namespace App\Models;

use App\Enums\AtmSessionStatus;
use App\Enums\SessionEndReason;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Laravel\Sanctum\PersonalAccessToken;

class AtmSession extends Model
{
    use HasFactory;

    protected $fillable = [
        'session_uuid',
        'card_id',
        'atm_id',
        'personal_access_token_id',
        'status',
        'started_at',
        'expires_at',
        'last_activity_at',
        'ended_at',
        'end_reason',
    ];

    protected function casts(): array
    {
        return [
            'status' => AtmSessionStatus::class,
            'end_reason' => SessionEndReason::class,
            'started_at' => 'datetime',
            'expires_at' => 'datetime',
            'last_activity_at' => 'datetime',
            'ended_at' => 'datetime',
        ];
    }

    public function card(): BelongsTo
    {
        return $this->belongsTo(Card::class);
    }

    public function atm(): BelongsTo
    {
        return $this->belongsTo(Atm::class);
    }

    public function token(): BelongsTo
    {
        return $this->belongsTo(
            PersonalAccessToken::class,
            'personal_access_token_id'
        );
    }

    public function isExpired(): bool
    {
        return $this->expires_at->isPast();
    }

    public function isActive(): bool
    {
        return $this->status === AtmSessionStatus::ACTIVE
            && !$this->isExpired()
            && $this->ended_at === null
            && $this->personal_access_token_id !== null;
    }

    public function hasTimedOut(
        int $timeoutSeconds = 120
    ): bool {
        $lastActivity = $this->last_activity_at
            ?? $this->started_at;

        return $lastActivity
            ->copy()
            ->addSeconds($timeoutSeconds)
            ->lessThanOrEqualTo(now());
    }

    public function remainingSeconds(): int
    {
        return max(
            0,
            (int) now()->diffInSeconds(
                $this->expires_at,
                false
            )
        );
    }
}

