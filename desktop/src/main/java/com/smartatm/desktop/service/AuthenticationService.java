/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.dto.LoginRequest;
import com.smartatm.desktop.dto.LoginResponse;
import com.smartatm.desktop.dto.LogoutResponse;
import com.smartatm.desktop.dto.SessionResponse;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionManager;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;


/**
 *
 * @author styve-ndabo
 */
public final class AuthenticationService {

    private final ApiClient apiClient;
    private final SessionManager sessionManager;

    private final AtomicBoolean authenticating =
            new AtomicBoolean(false);

    public AuthenticationService(
            ApiClient apiClient,
            SessionManager sessionManager
    ) {

        this.apiClient = Objects.requireNonNull(apiClient);

        this.sessionManager =
                Objects.requireNonNull(sessionManager);
    }

    public CompletableFuture<BankingSession> login(
            String cardNumber,
            String pin
    ) {

        if (!authenticating.compareAndSet(false, true)) {

            return CompletableFuture.failedFuture(
                    new IllegalStateException(
                            "Authentication already in progress."
                    )
            );
        }

        if (sessionManager.current().isPresent()) {

            authenticating.set(false);

            return CompletableFuture.failedFuture(
                    new IllegalStateException(
                            "Close the existing session first."
                    )
            );
        }

        LoginRequest request = new LoginRequest(
                cardNumber,
                pin,
                AppConfig.TERMINAL_ID
        );

        try {

            return apiClient.post(
                    "auth/login",
                    request,
                    null,
                    new TypeReference<
                            ApiResponse<LoginResponse>
                    >() {}
            ).thenApply(response -> {

                LoginResponse data =
                        requireData(response);

                return sessionManager.open(data);

            }).whenComplete((session, error) -> {
                authenticating.set(false);
            });

        } catch (RuntimeException exception) {

            authenticating.set(false);

            return CompletableFuture.failedFuture(
                    exception
            );
        }
    }

    public CompletableFuture<BankingSession> me() {

        final BankingSession current;

        try {
            current = sessionManager.requireSession();
        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(exception);
        }

        return apiClient.get(
                "auth/me",
                current.token(),
                new TypeReference<
                        ApiResponse<SessionResponse>
                >() {}
        ).thenApply(response -> {

            SessionResponse data = requireData(response);

            if (!sessionManager.refresh(current, data)) {

                throw new IllegalStateException(
                        "The local session has changed."
                );
            }

            return sessionManager.requireSession();

        }).whenComplete((session, error) -> {

            if (isSessionRejected(error)) {
                sessionManager.clearIfCurrent(current);
            }
        });
    }

    public CompletableFuture<Void> logout() {

        var existing = sessionManager.current();

        if (existing.isEmpty()) {

            return CompletableFuture.completedFuture(null);
        }

        BankingSession current = existing.get();

        // Clear sensitive data locally before network access.
        sessionManager.clearIfCurrent(current);

        return apiClient.post(
                "auth/logout",
                null,
                current.token(),
                new TypeReference<
                        ApiResponse<LogoutResponse>
                >() {}
        ).handle((response, error) -> {

            if (error != null) {

                Throwable cause = unwrap(error);

                // An already rejected token cannot be reused.
                if (cause instanceof ApiException apiError
                        && apiError.isUnauthorized()) {
                    return null;
                }

                throw new CompletionException(cause);
            }

            return null;
        });
    }

    public boolean isAuthenticating() {
        return authenticating.get();
    }

    private static <T> T requireData(
            ApiResponse<T> response
    ) {

        if (response == null
                || !response.success()
                || response.data() == null) {

            throw new ApiException(
                    200,
                    "INVALID_RESPONSE",
                    "Missing banking response data.",
                    Map.of()
            );
        }

        return response.data();
    }

    private static boolean isSessionRejected(
            Throwable error
    ) {

        if (error == null) {
            return false;
        }

        Throwable cause = unwrap(error);

        return cause instanceof ApiException apiError
                && (
                    apiError.isUnauthorized()
                    || apiError.isForbidden()
                    || "ATM_UNAVAILABLE".equals(
                            apiError.getCode()
                    )
                );
    }

    private static Throwable unwrap(Throwable error) {

        Throwable cause = error;

        while (cause instanceof CompletionException
                && cause.getCause() != null) {

            cause = cause.getCause();
        }

        return cause;
    }
}