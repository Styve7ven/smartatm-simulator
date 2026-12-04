<?php

namespace App\Enums;

enum Currency: string
{
    case USD = 'USD';
    case CDF = 'CDF';

    public function symbol(): string
    {
        return match ($this) {
            self::USD => '$',
            self::CDF => 'FC',
        };
    }

    public function label(): string
    {
        return match ($this) {
            self::USD => 'US Dollar',
            self::CDF => 'Congolese Franc',
        };
    }

    public function format(string $amount, string $locale = 'fr_CD'): string
    {
        $formatter = new \NumberFormatter(
            $locale,
            \NumberFormatter::CURRENCY
        );

        $formatted = $formatter->formatCurrency(
            (float) $amount,
            $this->value
        );

        if ($formatted === false) {
            throw new \RuntimeException(
                'Unable to format currency amount.'
            );
        }

        return $formatted;
    }
}
