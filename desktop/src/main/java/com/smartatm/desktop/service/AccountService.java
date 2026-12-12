/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;

import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionManager;
import com.smartatm.desktop.validation.BankingResponseValidator;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class AccountService {

    private final ApiClient apiClient;
    private final SessionManager sessionManager;

    public AccountService(
            ApiClient apiClient,
            SessionManager sessionManager
    ) {

        this.apiClient = Objects.requireNonNull(apiClient);

        this.sessionManager =
                Objects.requireNonNull(sessionManager);
    }

    public CompletableFuture<List<AccountDto>> getAccounts() {

        final BankingSession current;

        try {

            current = sessionManager.requireSession();

        } catch (RuntimeException exception) {

            return CompletableFuture.failedFuture(exception);
        }

        CompletableFuture<List<AccountDto>> operation =
                apiClient.get(
                        "accounts",
                        current.token(),
                        new TypeReference<
                                ApiResponse<List<AccountDto>>
                        >() {}
                ).thenApply(response -> {

                    sessionManager.requireCurrentSession(current);

                    if (response == null
                            || response.data() == null) {

                        throw new ApiException(
                                200,
                                "INVALID_RESPONSE",
                                "Missing account data.",
                                Map.of()
                        );
                    }

                    BankingResponseValidator.validateAccounts(
                            response.data()
                    );

                    List<AccountDto> accounts =
                            List.copyOf(response.data());

                    sessionManager.requireCurrentSession(current);

                    return accounts;

                }).whenComplete((accounts, error) -> {

                    if (error == null) {

                        return;
                    }

                    Throwable cause = error;

                    while (cause instanceof CompletionException
                            && cause.getCause() != null) {

                        cause = cause.getCause();
                    }

                    if (cause instanceof ApiException apiError
                            && (
                                apiError.isUnauthorized()
                                || apiError.isForbidden()
                                || "ATM_UNAVAILABLE".equals(
                                        apiError.getCode()
                                )
                            )) {

                        sessionManager.clearIfCurrent(current);
                    }
                });

        return operation.copy();
    }
}
