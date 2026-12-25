/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.service;

import com.smartatm.desktop.config.DepositRules;
import com.smartatm.desktop.dto.DepositRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class DepositRulesTest {

    private static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }

    @Test
    void usdRulesMatchBackend() {
        DepositRules rules = DepositRules.forCurrency("USD");
        assertEquals(amount("10.00"), rules.minimum());
        assertEquals(amount("1000.00"), rules.maximum());
        assertEquals(amount("10.00"), rules.multiple());
        assertEquals(0, rules.fee().signum());
    }

    @Test
    void cdfRulesMatchBackend() {
        DepositRules rules = DepositRules.forCurrency("CDF");
        assertEquals(amount("5000.00"), rules.minimum());
        assertEquals(amount("1000000.00"), rules.maximum());
        assertEquals(amount("5000.00"), rules.multiple());
        assertEquals(0, rules.fee().signum());
    }

    @Test
    void usdMinimumAndMaximumAreAccepted() {
        DepositRules rules = DepositRules.forCurrency("USD");
        assertTrue(rules.isValidAmount(amount("10")));
        assertTrue(rules.isValidAmount(amount("1000")));
    }

    @Test
    void cdfMinimumAndMaximumAreAccepted() {
        DepositRules rules = DepositRules.forCurrency("CDF");
        assertTrue(rules.isValidAmount(amount("5000")));
        assertTrue(rules.isValidAmount(amount("1000000")));
    }

    @Test
    void usdAmountsOutsideLimitsOrDenominationsAreRejected() {
        DepositRules rules = DepositRules.forCurrency("USD");
        for (String invalid : List.of("5", "15", "1001", "1010")) {
            assertFalse(rules.isValidAmount(amount(invalid)), invalid);
        }
    }

    @Test
    void cdfAmountsOutsideLimitsOrDenominationsAreRejected() {
        DepositRules rules = DepositRules.forCurrency("CDF");
        for (String invalid : List.of("1000", "7500", "1000001", "1005000")) {
            assertFalse(rules.isValidAmount(amount(invalid)), invalid);
        }
    }

    @Test
    void nullZeroAndNegativeAmountsAreRejected() {
        for (String currency : List.of("USD", "CDF")) {
            DepositRules rules = DepositRules.forCurrency(currency);
            assertFalse(rules.isValidAmount(null));
            assertFalse(rules.isValidAmount(BigDecimal.ZERO));
            assertFalse(rules.isValidAmount(amount("-10000")));
        }
    }

    @Test
    void decimalPrecisionIsValidatedWithoutRounding() {
        DepositRules usd = DepositRules.forCurrency("USD");
        DepositRules cdf = DepositRules.forCurrency("CDF");
        assertTrue(usd.isValidAmount(amount("100.000")));
        assertFalse(usd.isValidAmount(amount("100.001")));
        assertTrue(cdf.isValidAmount(amount("5000.00")));
        assertFalse(cdf.isValidAmount(amount("5000.001")));
    }

    @Test
    void allPresetsAreValidAndImmutable() {
        for (String currency : List.of("USD", "CDF")) {
            DepositRules rules = DepositRules.forCurrency(currency);
            assertEquals(6, rules.presets().size());
            assertTrue(rules.presets().stream().allMatch(rules::isValidAmount));
            assertThrows(UnsupportedOperationException.class,
                    () -> rules.presets().add(amount("100")));
        }
    }

    @Test
    void netCreditSubtractsFeesNotAddsThem() {
        assertEquals(0, DepositRules.forCurrency("USD")
                .netCredit(amount("100.00")).compareTo(amount("100.00")));

        DepositRules withFee = new DepositRules(
                amount("10"), amount("1000"), amount("10"),
                amount("2.00"), List.of(amount("100"))
        );
        assertEquals(amount("98.00"), withFee.netCredit(amount("100.00")));
    }

    @Test
    void unsupportedCurrencyIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> DepositRules.forCurrency("EUR"));
    }

    @Test
    void depositRequestUsesPlainDecimalAndUniqueUuid() {
        DepositRequest first = DepositRequest.create(1, amount("1E+2"));
        DepositRequest second = DepositRequest.create(1, amount("100"));
        assertEquals(1L, first.accountId());
        assertEquals("100.00", first.amount());
        assertEquals("100.00", second.amount());
        assertEquals(first.idempotencyKey(),
                UUID.fromString(first.idempotencyKey()).toString());
        assertNotEquals(first.idempotencyKey(), second.idempotencyKey());
        assertThrows(ArithmeticException.class,
                () -> DepositRequest.create(1, amount("100.001")));
    }
}