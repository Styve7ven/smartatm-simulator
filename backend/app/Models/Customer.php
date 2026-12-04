<?php

namespace App\Models;

use App\Enums\CustomerStatus;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Relations\HasMany;

class Customer extends Model
{
    use HasFactory;

    protected $fillable = [
        'customer_number',
        'first_name',
        'last_name',
        'email',
        'phone',
        'status',
    ];

    protected function casts(): array
    {
        return [
            'status' => CustomerStatus::class,
        ];
    }

    public function accounts(): HasMany
    {
        return $this->hasMany(Account::class);
    }

    public function cards(): HasMany
    {
        return $this->hasMany(Card::class);
    }

    public function fullName(): string
    {
        return trim(
            $this->first_name . ' ' . $this->last_name
        );
    }

    public function isActive(): bool
    {
        return $this->status === CustomerStatus::ACTIVE;
    }
}

