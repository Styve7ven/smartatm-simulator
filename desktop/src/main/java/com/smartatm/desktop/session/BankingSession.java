/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.session;

import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.dto.AtmDto;
import com.smartatm.desktop.dto.CardDto;
import com.smartatm.desktop.dto.CustomerDto;
import com.smartatm.desktop.dto.LoginResponse;
import com.smartatm.desktop.dto.SessionDto;
import com.smartatm.desktop.dto.SessionResponse;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.validation.BankingResponseValidator;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 *
 * @author styve-ndabo
 */
public record BankingSession(
        String token,
        SessionDto session,
        CustomerDto customer,
        CardDto card,
        AtmDto terminal,
        List<AccountDto> accounts
) {

    public BankingSession {

        BankingResponseValidator.validateToken(token);

        BankingResponseValidator.validateSession(session);

        BankingResponseValidator.validateCustomer(customer);

        BankingResponseValidator.validateCard(card);

        BankingResponseValidator.validateTerminal(terminal);

        BankingResponseValidator.validateAccounts(accounts);

        accounts = List.copyOf(accounts);
    }

    public static BankingSession fromLogin(
        LoginResponse response
    ) {

        Objects.requireNonNull(response);

        BankingResponseValidator.validateTokenType(
                response.tokenType()
        );

        return new BankingSession(
                response.token(),
                response.session(),
                response.customer(),
                response.card(),
                response.terminal(),
                response.accounts()
        );
    }

    public BankingSession refreshed(
        SessionResponse response
    ) {

        Objects.requireNonNull(response);

        BankingSession updated = new BankingSession(
                token,
                response.session(),
                response.customer(),
                response.card(),
                response.terminal(),
                response.accounts()
        );

        if (!Objects.equals(
                session.uuid(),
                updated.session().uuid()
        ) || !Objects.equals(
                customer.customerNumber(),
                updated.customer().customerNumber()
        ) || !Objects.equals(
                card.maskedNumber(),
                updated.card().maskedNumber()
        ) || !Objects.equals(
                terminal.code(),
                updated.terminal().code()
        )) {

            throw new ApiException(
                    200,
                    "INVALID_BANKING_DATA",
                    "Banking session identity mismatch.",
                    Map.of()
            );
        }

        return updated;
    }

    public Optional<AccountDto> defaultAccount() {

        return accounts.stream()
                .filter(AccountDto::defaultAccount)
                .findFirst()
                .or(() -> accounts.stream().findFirst());
    }

    public Optional<AccountDto> accountByCurrency(
            String currency
    ) {

        return accounts.stream()
                .filter(account ->
                        account.currency()
                                .equalsIgnoreCase(currency)
                )
                .findFirst();
    }

    @Override
    public String toString() {

        return "BankingSession["
                + "token=REDACTED"
                + ", status=" + session.status()
                + ", accounts=" + accounts.size()
                + "]";
    }
}
