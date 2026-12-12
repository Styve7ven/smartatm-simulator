/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.validation;

import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.dto.AtmDto;
import com.smartatm.desktop.dto.CardDto;
import com.smartatm.desktop.dto.CustomerDto;
import com.smartatm.desktop.dto.SessionDto;
import com.smartatm.desktop.exception.ApiException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 *
 * @author styve-ndabo
 */
public final class BankingResponseValidator {

    private static final Set<String> SUPPORTED_CURRENCIES =
            Set.of("USD", "CDF");

    private static final Set<String> SUPPORTED_ACCOUNT_TYPES =
            Set.of("CURRENT", "SAVINGS");

    private BankingResponseValidator() {
    }

    public static void validateToken(String token) {

        requireText(token, "Authentication token");
    }

    public static void validateTokenType(String tokenType) {

        require(
                "Bearer".equalsIgnoreCase(tokenType),
                "Unsupported authentication token type."
        );
    }

    public static void validateSession(SessionDto session) {

        require(session != null, "Missing session.");

        requireText(session.uuid(), "Session identifier");

        require(
                "ACTIVE".equals(session.status()),
                "Invalid session status."
        );

        require(
                session.startedAt() != null
                && session.expiresAt() != null,
                "Missing session timestamps."
        );

        require(
                session.expiresAt().isAfter(session.startedAt()),
                "Invalid session expiration timestamp."
        );

        require(
                session.expiresIn() > 0,
                "Invalid remaining session duration."
        );

        require(
                session.idleTimeout() > 0,
                "Invalid inactivity timeout."
        );

        require(
                session.idleExpiresIn() > 0
                && session.idleExpiresIn() <= session.idleTimeout(),
                "Invalid remaining inactivity duration."
        );
    }

    public static void validateCustomer(CustomerDto customer) {

        require(customer != null, "Missing customer.");

        requireText(
                customer.customerNumber(),
                "Customer identifier"
        );

        requireText(customer.firstName(), "Customer first name");
        requireText(customer.lastName(), "Customer last name");
        requireText(customer.fullName(), "Customer full name");
    }

    public static void validateCard(CardDto card) {

        require(card != null, "Missing card.");

        requireText(card.maskedNumber(), "Masked card number");
        requireText(card.cardholderName(), "Cardholder name");
        requireText(card.expiresAt(), "Card expiration date");

        require(
                card.maskedNumber()
                        .matches("\\*{4} \\*{4} \\*{4} [0-9]{4}"),
                "Invalid masked card number."
        );

        require(
                card.expiresAt().matches("(0[1-9]|1[0-2])/[0-9]{2}"),
                "Invalid card expiration format."
        );

        require(
                "ACTIVE".equals(card.status()),
                "Invalid card status."
        );
    }

    public static void validateTerminal(AtmDto terminal) {

        require(terminal != null, "Missing ATM terminal.");

        requireText(terminal.code(), "Terminal identifier");
        requireText(terminal.name(), "Terminal name");

        require(
                terminal.operational()
                && "ACTIVE".equals(terminal.status()),
                "ATM terminal is not operational."
        );

        require(
                terminal.supportedCurrencies() != null
                && !terminal.supportedCurrencies().isEmpty(),
                "Missing terminal currencies."
        );

        for (String currency : terminal.supportedCurrencies()) {

            validateCurrency(currency);
        }
    }

    public static void validateAccount(AccountDto account) {

        require(account != null, "Missing account.");

        require(
                account.id() > 0,
                "Invalid account identifier."
        );

        requireText(
                account.maskedNumber(),
                "Masked account number"
        );

        require(
                account.maskedNumber().matches("\\*{4}[0-9]{4}"),
                "Invalid masked account number."
        );

        validateCurrency(account.currency());

        require(
                account.accountType() != null
                && SUPPORTED_ACCOUNT_TYPES.contains(
                        account.accountType()
                ),
                "Unsupported account type."
        );

        require(
                account.balance() != null,
                "Missing account balance."
        );

        require(
                account.balance().signum() >= 0,
                "Negative account balance."
        );

        require(
                account.balance().stripTrailingZeros().scale() <= 2,
                "Invalid account balance precision."
        );

        require(
                "ACTIVE".equals(account.status()),
                "Invalid account status."
        );
    }

    public static void validateAccounts(List<AccountDto> accounts) {

        require(accounts != null, "Missing account list.");

        Set<Long> accountIds = new HashSet<>();

        for (AccountDto account : accounts) {

            validateAccount(account);

            require(
                    accountIds.add(account.id()),
                    "Duplicate account identifier."
            );
        }
    }

    public static void validateCurrency(String currency) {

        require(
                currency != null
                && SUPPORTED_CURRENCIES.contains(currency),
                "Unsupported currency."
        );
    }

    private static void requireText(
            String value,
            String field
    ) {

        require(
                value != null && !value.isBlank(),
                field + " is required."
        );
    }

    private static void require(
            boolean condition,
            String message
    ) {

        if (!condition) {

            throw new ApiException(
                    200,
                    "INVALID_BANKING_DATA",
                    message,
                    Map.of()
            );
        }
    }
}