<?php

namespace App\Models;

use App\Enums\AccountStatus;
use App\Enums\AccountType;
use App\Enums\Currency;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\BelongsToMany;
use Illuminate\Database\Eloquent\Relations\HasMany;

class Account extends Model
{
    use HasFactory;

    protected $fillable = [
        'customer_id',
        'account_number',
        'account_type',
        'currency',
        'status',
    ];

    protected function casts(): array
    {
        return [
            'account_type' => AccountType::class,
            'currency' => Currency::class,
            'balance' => 'decimal:2',
            'status' => AccountStatus::class,
        ];
    }

    public function customer(): BelongsTo
    {
        return $this->belongsTo(Customer::class);
    }

    public function cards(): BelongsToMany
    {
        return $this->belongsToMany(
            Card::class,
            'card_accounts'
        )
            ->withPivot('is_default')
            ->withTimestamps();
    }

    public function isActive(): bool
    {
        return $this->status === AccountStatus::ACTIVE;
    }

    public function formattedBalance(
        string $locale = 'fr_CD'
    ): string {
        return $this->currency->format(
            $this->balance,
            $locale
        );
    }

    public function hasSufficientBalance(
        string $amount
    ): bool {
        return bccomp($amount, '0', 2) > 0
            && bccomp($this->balance, $amount, 2) >= 0;
    }

    public function maskedAccountNumber(): string
    {
        return '****' . substr($this->account_number, -4);
    }

    public function transactions(): HasMany
    {
        return $this->hasMany(Transaction::class);
    }
}
