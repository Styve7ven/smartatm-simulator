<?php

namespace App\Models;

use App\Enums\AtmStatus;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Relations\HasMany;

class Atm extends Model
{
    use HasFactory;

    protected $fillable = [
        'terminal_code',
        'name',
        'location',
        'status',
        'last_seen_at',
    ];

    protected function casts(): array
    {
        return [
            'status' => AtmStatus::class,
            'last_seen_at' => 'datetime',
        ];
    }

    public function sessions(): HasMany
    {
        return $this->hasMany(AtmSession::class);
    }

    public function isOperational(): bool
    {
        return $this->status === AtmStatus::ACTIVE;
    }

    public function isUnderMaintenance(): bool
    {
        return $this->status === AtmStatus::MAINTENANCE;
    }
}

