/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.validation;

import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.dto.AtmDto;
import com.smartatm.desktop.dto.CardDto;
import com.smartatm.desktop.dto.CustomerDto;
import com.smartatm.desktop.dto.SessionDto;
import com.smartatm.desktop.exception.ApiException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class BankingResponseValidatorTest {

    private AccountDto account(
            long id,
            String currency,
            BigDecimal balance,
            String type,
            String status
    ) {

        return new AccountDto(
                id,
                "****0001",
                type,
                currency,
                balance,
                "2 500,00 $",
                status,
                true
        );
    }

    private AccountDto validAccount() {

        return account(
                1,
                "USD",
                new BigDecimal("2500.00"),
                "CURRENT",
                "ACTIVE"
        );
    }

    private SessionDto session(
            String uuid,
            String status,
            long remaining,
            long idleRemaining
    ) {

        OffsetDateTime now = OffsetDateTime.now();

        return new SessionDto(
                uuid,
                status,
                now,
                now.plusMinutes(10),
                remaining,
                120,
                idleRemaining
        );
    }

    private void assertInvalid(Runnable action) {

        ApiException exception = assertThrows(
                ApiException.class,
                action::run
        );

        assertEquals(
                "INVALID_BANKING_DATA",
                exception.getCode()
        );
    }

    @Test
    void validTokenIsAccepted() {

        assertDoesNotThrow(() ->
                BankingResponseValidator.validateToken("demo-token")
        );
    }

    @Test
    void blankTokenIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateToken(" ")
        );
    }

    @Test
    void unsupportedTokenTypeIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateTokenType("Basic")
        );
    }

    @Test
    void validSessionIsAccepted() {

        assertDoesNotThrow(() ->
                BankingResponseValidator.validateSession(
                        session("demo-session", "ACTIVE", 600, 120)
                )
        );
    }

    @Test
    void missingSessionIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateSession(null)
        );
    }

    @Test
    void missingSessionIdentifierIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateSession(
                        session(null, "ACTIVE", 600, 120)
                )
        );
    }

    @Test
    void inactiveSessionIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateSession(
                        session("demo-session", "TERMINATED", 600, 120)
                )
        );
    }

    @Test
    void expiredSessionIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateSession(
                        session("demo-session", "ACTIVE", 0, 120)
                )
        );
    }

    @Test
    void invalidIdleDurationIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateSession(
                        session("demo-session", "ACTIVE", 600, 121)
                )
        );
    }

    @Test
    void validCustomerIsAccepted() {

        assertDoesNotThrow(() ->
                BankingResponseValidator.validateCustomer(
                        new CustomerDto(
                                "CUS-000001",
                                "Alex",
                                "Demo",
                                "Alex Demo"
                        )
                )
        );
    }

    @Test
    void missingCustomerIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateCustomer(null)
        );
    }

    @Test
    void validCardIsAccepted() {

        assertDoesNotThrow(() ->
                BankingResponseValidator.validateCard(
                        new CardDto(
                                "**** **** **** 0001",
                                "ALEX DEMO",
                                "12/29",
                                "ACTIVE"
                        )
                )
        );
    }

    @Test
    void unmaskedCardIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateCard(
                        new CardDto(
                                "9999000000000001",
                                "ALEX DEMO",
                                "12/29",
                                "ACTIVE"
                        )
                )
        );
    }

    @Test
    void unavailableTerminalIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateTerminal(
                        new AtmDto(
                                "ATM-001",
                                "Smart Bank",
                                "Goma",
                                "MAINTENANCE",
                                false,
                                List.of("USD", "CDF")
                        )
                )
        );
    }

    @Test
    void validUsdAccountIsAccepted() {

        assertDoesNotThrow(() ->
                BankingResponseValidator.validateAccount(
                        validAccount()
                )
        );
    }

    @Test
    void validCdfAccountIsAccepted() {

        assertDoesNotThrow(() ->
                BankingResponseValidator.validateAccount(
                        account(
                                2,
                                "CDF",
                                new BigDecimal("5000000.00"),
                                "SAVINGS",
                                "ACTIVE"
                        )
                )
        );
    }

    @Test
    void unsupportedCurrencyIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateCurrency("EUR")
        );
    }

    @Test
    void invalidAccountIdentifierIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateAccount(
                        account(
                                0, "USD", BigDecimal.ZERO,
                                "CURRENT", "ACTIVE"
                        )
                )
        );
    }

    @Test
    void nullBalanceIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateAccount(
                        account(
                                1, "USD", null,
                                "CURRENT", "ACTIVE"
                        )
                )
        );
    }

    @Test
    void negativeBalanceIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateAccount(
                        account(
                                1, "USD", new BigDecimal("-100.00"),
                                "CURRENT", "ACTIVE"
                        )
                )
        );
    }

    @Test
    void excessiveBalancePrecisionIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateAccount(
                        account(
                                1, "USD", new BigDecimal("12.345"),
                                "CURRENT", "ACTIVE"
                        )
                )
        );
    }

    @Test
    void duplicateAccountIdentifiersAreRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateAccounts(
                        List.of(validAccount(), validAccount())
                )
        );
    }

    @Test
    void nullAccountListIsRejected() {

        assertInvalid(() ->
                BankingResponseValidator.validateAccounts(null)
        );
    }

    @Test
    void emptyAccountListIsAccepted() {

        assertDoesNotThrow(() ->
                BankingResponseValidator.validateAccounts(List.of())
        );
    }
}
