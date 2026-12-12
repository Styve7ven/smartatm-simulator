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

import com.smartatm.desktop.session.TokenRevocationStatus;

import java.util.HashSet;
import java.util.Set;


/**
 *
 * @author styve-ndabo
 */
public final class AuthenticationService {

    private final ApiClient apiClient;
    private final SessionManager sessionManager;

    private boolean shuttingDown;

    private CompletableFuture<Void> authenticationCompletion =
            CompletableFuture.completedFuture(null);

    private Throwable pendingRevocationFailure;

    private final Set<
        CompletableFuture<TokenRevocationStatus>
        > pendingRevocations = new HashSet<>();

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

    public synchronized CompletableFuture<BankingSession> login(
        String cardNumber,
        String pin
    ) {

        if (!beginAuthentication()) {

            return CompletableFuture.failedFuture(
                    new IllegalStateException(
                            "Authentication unavailable or already in progress."
                    )
            );
        }

        final long expectedGeneration;

        synchronized (sessionManager) {

            if (sessionManager.current().isPresent()) {

                finishAuthentication();

                return CompletableFuture.failedFuture(
                        new IllegalStateException(
                                "Close the existing session first."
                        )
                );
            }

            expectedGeneration = sessionManager.generation();
        }

        LoginRequest request = new LoginRequest(
                cardNumber,
                pin,
                AppConfig.TERMINAL_ID
        );

        try {

            CompletableFuture<BankingSession> operation =
                    apiClient.post(
                            "auth/login",
                            request,
                            null,
                            new TypeReference<
                                    ApiResponse<LoginResponse>
                            >() {}
                    ).thenCompose(response -> {

                        LoginResponse data =
                                requireData(response);

                        final java.util.Optional<BankingSession> opened;

                        try {

                            validateLoginContext(request, data);

                            opened = sessionManager.openIfGeneration(
                                    expectedGeneration,
                                    data
                            );

                        } catch (RuntimeException exception) {

                            return revokeRejectedLogin(
                                    data.token(),
                                    exception
                            );
                        }

                        if (opened.isPresent()) {

                            return CompletableFuture.completedFuture(
                                    opened.get()
                            );
                        }

                        return revokeRejectedLogin(
                                data.token(),
                                new ApiException(
                                        409,
                                        "AUTHENTICATION_CANCELLED",
                                        "Authentication is no longer valid.",
                                        Map.of()
                                )
                        );
                    });

            CompletableFuture<BankingSession> internalCompletion =
                    operation.whenComplete((session, error) -> {

                        finishAuthentication();
                    });

            // Protect the internal authentication lifecycle.
            return internalCompletion.copy();

        } catch (RuntimeException exception) {

            finishAuthentication();

            return CompletableFuture.failedFuture(exception);
        }
    }

    private CompletableFuture<BankingSession> revokeRejectedLogin(
        String token,
        RuntimeException originalError
    ) {

        return revokeTracked(token)
                .<BankingSession>thenApply(status -> {

                    if (status == TokenRevocationStatus.UNCONFIRMED) {

                        throw new ApiException(
                                503,
                                "TOKEN_REVOCATION_UNCONFIRMED",
                                "Remote token revocation could not be confirmed.",
                                Map.of()
                        );
                    }

                    throw originalError;
                });
    }

    public synchronized
        CompletableFuture<TokenRevocationStatus>
        logoutWithStatus() {

        var existing = sessionManager.detach();

        if (existing.isEmpty()) {

            return CompletableFuture.completedFuture(
                    TokenRevocationStatus.NOT_REQUIRED
            );
        }

        return revokeTracked(
                existing.get().token()
        );
    }

    public synchronized
        CompletableFuture<TokenRevocationStatus>
        logoutIfCurrentWithStatus(
                BankingSession expected
        ) {

        var detached =
                sessionManager.detachIfCurrent(expected);

        if (detached.isEmpty()) {

            return CompletableFuture.completedFuture(
                    TokenRevocationStatus.NOT_REQUIRED
            );
        }

        return revokeTracked(
                detached.get().token()
        );
    }

    private synchronized void recordRevocationFailure(
        Throwable error
    ) {

        if (pendingRevocationFailure == null) {

            pendingRevocationFailure = error;
        }
    }

    public CompletableFuture<BankingSession> me() {

        final BankingSession current;

        try {

            current = sessionManager.requireSession();

        } catch (RuntimeException exception) {

            return CompletableFuture.failedFuture(exception);
        }

        CompletableFuture<BankingSession> operation =
                apiClient.get(
                        "auth/me",
                        current.token(),
                        new TypeReference<
                                ApiResponse<SessionResponse>
                        >() {}
                ).thenApply(response -> {

                    SessionResponse data = requireData(response);

                    return sessionManager.refreshCurrentSession(
                            current,
                            data
                    );

                }).whenComplete((session, error) -> {

                    if (isSessionRejected(error)) {

                        sessionManager.clearIfCurrent(current);
                    }
                });

        return operation.copy();
    }

    private void validateLoginContext(
        LoginRequest request,
        LoginResponse response
    ) {

        if (response.terminal() == null
                || !Objects.equals(
                        request.terminalCode(),
                        response.terminal().code()
                )) {

            throw new ApiException(
                    200,
                    "INVALID_BANKING_DATA",
                    "ATM terminal identifier mismatch.",
                    Map.of()
            );
        }

        String cardNumber = request.cardNumber();

        if (cardNumber == null
                || !cardNumber.matches("[0-9]{16}")) {

            throw new ApiException(
                    200,
                    "INVALID_BANKING_DATA",
                    "Invalid requested card number.",
                    Map.of()
            );
        }

        String expectedMaskedNumber =
                "**** **** **** "
                + cardNumber.substring(cardNumber.length() - 4);

        if (response.card() == null
                || !expectedMaskedNumber.equals(
                        response.card().maskedNumber()
                )) {

            throw new ApiException(
                    200,
                    "INVALID_BANKING_DATA",
                    "Card identifier mismatch.",
                    Map.of()
            );
        }
    }

    public CompletableFuture<Void> logout() {

        return logoutWithStatus()
                .thenAccept(
                        AuthenticationService::requireAcceptableRevocation
                );
    }

    public CompletableFuture<Void> logoutIfCurrent(
        BankingSession expected
    ) {

        return logoutIfCurrentWithStatus(expected)
                .thenAccept(
                        AuthenticationService::requireAcceptableRevocation
                );
    }

    private static void requireAcceptableRevocation(
        TokenRevocationStatus status
    ) {

        if (!status.isAcceptableForShutdown()) {

            throw new ApiException(
                    503,
                    "TOKEN_REVOCATION_UNCONFIRMED",
                    "Remote token revocation could not be confirmed.",
                    Map.of()
            );
        }
    }

    public synchronized int pendingRevocationCount() {

        return pendingRevocations.size();
    }

    public synchronized CompletableFuture<Void>
        awaitPendingRevocations() {

        CompletableFuture<?>[] operations =
                pendingRevocations.toArray(
                        CompletableFuture<?>[]::new
                );

        return CompletableFuture.allOf(operations)
                .thenRun(() -> {

                    synchronized (this) {

                        if (pendingRevocationFailure != null) {

                            throw new CompletionException(
                                    pendingRevocationFailure
                            );
                        }
                    }
                }).copy();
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

    private CompletableFuture<TokenRevocationStatus> revokeToken(
        String token
    ) {

        if (token == null || token.isBlank()) {

            return CompletableFuture.failedFuture(
                    new IllegalArgumentException(
                            "A valid token is required."
                    )
            );
        }

        try {

            return apiClient.post(
                    "auth/logout",
                    null,
                    token,
                    new TypeReference<
                            ApiResponse<LogoutResponse>
                    >() {}
            ).handle((response, error) -> {

                if (error != null) {

                    Throwable cause = unwrap(error);

                    if (cause instanceof ApiException apiError
                            && apiError.isUnauthorized()) {

                        return TokenRevocationStatus
                                .ALREADY_UNUSABLE;
                    }

                    throw new CompletionException(cause);
                }

                requireData(response);

                return TokenRevocationStatus.CONFIRMED;
            });

        } catch (RuntimeException exception) {

            return CompletableFuture.failedFuture(
                    exception
            );
        }
    }

    private synchronized
        CompletableFuture<TokenRevocationStatus>
        revokeTracked(String token) {

        CompletableFuture<TokenRevocationStatus> operation =
                new CompletableFuture<>();

        pendingRevocations.add(operation);

        revokeToken(token).whenComplete((status, error) -> {

            TokenRevocationStatus result;

            synchronized (this) {

                if (error != null) {

                    recordRevocationFailure(
                            new ApiException(
                                    503,
                                    "TOKEN_REVOCATION_UNCONFIRMED",
                                    "Remote token revocation could not be confirmed.",
                                    unwrap(error)
                            )
                    );

                    result = TokenRevocationStatus.UNCONFIRMED;

                } else {

                    result = status;
                }

                pendingRevocations.remove(operation);
            }

            operation.complete(result);
        });

        return operation.copy();
    }

    private synchronized boolean beginAuthentication() {

        if (shuttingDown
                || !authenticating.compareAndSet(false, true)) {

            return false;
        }

        authenticationCompletion =
                new CompletableFuture<>();

        return true;
    }

    private void finishAuthentication() {

        CompletableFuture<Void> completion;

        Throwable failure;

        synchronized (this) {

            completion = authenticationCompletion;

            failure = pendingRevocationFailure;

            authenticating.set(false);
        }

        if (failure == null) {

            completion.complete(null);

        } else {

            completion.completeExceptionally(failure);
        }
    }

    public synchronized CompletableFuture<Void> prepareShutdown() {

        shuttingDown = true;

        return authenticationCompletion.thenRun(() -> {

            synchronized (this) {

                if (pendingRevocationFailure != null) {

                    throw new CompletionException(
                            pendingRevocationFailure
                    );
                }
            }
        }).copy();
    }
}