<?php

namespace Tests\Unit;

use App\Enums\Currency;
use PHPUnit\Framework\TestCase;

class CurrencyTest extends TestCase
{
    public function test_supported_currencies(): void
    {
        $currencies = array_map(
            static fn (Currency $currency): string =>
                $currency->value,
            Currency::cases()
        );

        $this->assertSame(
            ['USD', 'CDF'],
            $currencies
        );
    }

    public function test_currency_symbols(): void
    {
        $this->assertSame(
            '$',
            Currency::USD->symbol()
        );

        $this->assertSame(
            'FC',
            Currency::CDF->symbol()
        );
    }

    public function test_currency_labels(): void
    {
        $this->assertSame(
            'US Dollar',
            Currency::USD->label()
        );

        $this->assertSame(
            'Congolese Franc',
            Currency::CDF->label()
        );
    }

    public function test_usd_currency_formatting(): void
    {
        $formatted = Currency::USD->format(
            '2500.00',
            'en_US'
        );

        $this->assertSame(
            '$2,500.00',
            $formatted
        );
    }

    public function test_cdf_currency_formatting(): void
    {
        $formatted = Currency::CDF->format(
            '5000000.00',
            'fr_CD'
        );

        $normalized = preg_replace(
            '/\s+/u',
            ' ',
            $formatted
        );

        $this->assertStringContainsString(
            '5 000 000',
            $normalized
        );

        $this->assertStringContainsString(
            'FC',
            $normalized
        );
    }

    public function test_unsupported_currency_is_rejected(): void
    {
        $this->assertNull(
            Currency::tryFrom('EUR')
        );
    }
}
