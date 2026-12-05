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

import java.util.List;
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

        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException(
                    "A valid token is required."
            );
        }

        Objects.requireNonNull(session);
        Objects.requireNonNull(customer);
        Objects.requireNonNull(card);
        Objects.requireNonNull(terminal);

        accounts = List.copyOf(accounts);
    }

    public static BankingSession fromLogin(
            LoginResponse response
    ) {
        Objects.requireNonNull(response);

        if (!"Bearer".equalsIgnoreCase(
                response.tokenType()
        )) {
            throw new IllegalArgumentException(
                    "Unsupported token type."
            );
        }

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

        if (!Objects.equals(
                session.uuid(),
                response.session().uuid()
        )) {
            throw new IllegalArgumentException(
                    "Session identifier mismatch."
            );
        }

        return new BankingSession(
                token,
                response.session(),
                response.customer(),
                response.card(),
                response.terminal(),
                response.accounts()
        );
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
