<?php

namespace App\Models;

use App\Enums\CardStatus;
use Illuminate\Foundation\Auth\User as Authenticatable;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\BelongsToMany;
use Illuminate\Database\Eloquent\Relations\HasMany;
use Illuminate\Support\Facades\Hash;
use Laravel\Sanctum\HasApiTokens;

class Card extends Authenticatable
{
    use HasApiTokens, HasFactory;

    protected $fillable = [
        'customer_id',
        'card_number',
        'cardholder_name',
        'expires_at',
        'status',
    ];

    protected $hidden = [
        'pin_hash',
        'card_number',
    ];

    protected function casts(): array
    {
        return [
            'expires_at' => 'date',
            'status' => CardStatus::class,
            'failed_pin_attempts' => 'integer',
            'blocked_at' => 'datetime',
            'last_used_at' => 'datetime',
            'pin_hash' => 'hashed',
        ];
    }

    public function customer(): BelongsTo
    {
        return $this->belongsTo(Customer::class);
    }

    public function accounts(): BelongsToMany
    {
        return $this->belongsToMany(
            Account::class,
            'card_accounts'
        )
            ->withPivot('is_default')
            ->withTimestamps();
    }

    public function sessions(): HasMany
    {
        return $this->hasMany(AtmSession::class);
    }

    public function isActive(): bool
    {
        return $this->status === CardStatus::ACTIVE;
    }

    public function isBlocked(): bool
    {
        return $this->status === CardStatus::BLOCKED;
    }

    public function isExpired(): bool
    {
        return $this->expires_at
            ->copy()
            ->endOfDay()
            ->isPast();
    }

    public function canAuthenticate(): bool
    {
        return $this->isActive()
            && !$this->isExpired()
            && $this->customer?->isActive() === true;
    }

    public function verifyPin(string $pin): bool
    {
        return Hash::check($pin, $this->pin_hash);
    }

    public function maskedCardNumber(): string
    {
        return '**** **** **** '
            . substr($this->card_number, -4);
    }
}

