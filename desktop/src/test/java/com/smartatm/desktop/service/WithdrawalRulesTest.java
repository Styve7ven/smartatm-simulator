/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartatm.desktop.config.WithdrawalRules;
import com.smartatm.desktop.dto.WithdrawalRequest;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
/**
 *
 * @author styve-ndabo
 */
class WithdrawalRulesTest {

    @Test
    void usdMinimumIsAccepted() {
        assertTrue(usd().isValidAmount(amount("10")));
    }

    @Test
    void usdMaximumIsAccepted() {
        assertTrue(usd().isValidAmount(amount("1000")));
    }

    @Test
    void usdBelowMinimumIsRejected() {
        assertFalse(usd().isValidAmount(amount("5")));
    }

    @Test
    void usdAboveMaximumIsRejected() {
        assertFalse(usd().isValidAmount(amount("1010")));
    }

    @Test
    void invalidUsdDenominationIsRejected() {
        assertFalse(usd().isValidAmount(amount("25")));
    }

    @Test
    void cdfMinimumIsAccepted() {
        assertTrue(cdf().isValidAmount(amount("5000")));
    }

    @Test
    void cdfMaximumIsAccepted() {
        assertTrue(cdf().isValidAmount(amount("1000000")));
    }

    @Test
    void invalidCdfDenominationIsRejected() {
        assertFalse(cdf().isValidAmount(amount("12500")));
    }

    @Test
    void negativeAmountIsRejected() {
        assertFalse(usd().isValidAmount(amount("-100")));
    }

    @Test
    void zeroAmountIsRejected() {
        assertFalse(usd().isValidAmount(BigDecimal.ZERO));
    }

    @Test
    void nullAmountIsRejected() {
        assertFalse(usd().isValidAmount(null));
    }

    @Test
    void invalidPrecisionIsRejected() {
        assertFalse(usd().isValidAmount(amount("100.001")));
    }

    @Test
    void unsupportedCurrencyIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> WithdrawalRules.forCurrency("EUR")
        );
    }

    @Test
    void withdrawalRequestUsesDecimalString() throws Exception {

        WithdrawalRequest request =
                WithdrawalRequest.create(1, amount("100"));

        var json = new ObjectMapper().readTree(
                new ObjectMapper().writeValueAsString(request)
        );

        assertEquals(1, json.get("account_id").asLong());
        assertTrue(json.get("amount").isTextual());
        assertEquals("100.00", json.get("amount").asText());

        assertDoesNotThrow(() ->
                UUID.fromString(
                        json.get("idempotency_key").asText()
                )
        );
    }

    @Test
    void separateOperationsHaveDifferentKeys() {

        var first = WithdrawalRequest.create(1, amount("100"));
        var second = WithdrawalRequest.create(1, amount("100"));

        assertNotEquals(
                first.idempotencyKey(),
                second.idempotencyKey()
        );
    }

    @Test
    void presetsRespectWithdrawalRules() {

        assertTrue(
                usd().presets().stream().allMatch(usd()::isValidAmount)
        );

        assertTrue(
                cdf().presets().stream().allMatch(cdf()::isValidAmount)
        );
    }

    private WithdrawalRules usd() {
        return WithdrawalRules.forCurrency("USD");
    }

    private WithdrawalRules cdf() {
        return WithdrawalRules.forCurrency("CDF");
    }

    private BigDecimal amount(String value) {
        return new BigDecimal(value);
    }
}
