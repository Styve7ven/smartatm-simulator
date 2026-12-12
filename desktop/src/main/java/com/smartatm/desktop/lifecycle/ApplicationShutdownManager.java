/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.lifecycle;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.service.AuthenticationService;
import com.smartatm.desktop.session.SessionLifecycleManager;
import com.smartatm.desktop.session.SessionTerminationReason;

import com.smartatm.desktop.exception.ApiException;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

/**
 *
 * @author styve-ndabo
 */
public final class ApplicationShutdownManager {

    private final AuthenticationService authenticationService;

    private final SessionLifecycleManager sessionLifecycleManager;

    private final Duration timeout;

    private CompletableFuture<Void> shutdownFuture;

    public ApplicationShutdownManager(
            AuthenticationService authenticationService,
            SessionLifecycleManager sessionLifecycleManager
    ) {

        this(
                authenticationService,
                sessionLifecycleManager,
                AppConfig.SHUTDOWN_TIMEOUT
        );
    }

    public ApplicationShutdownManager(
            AuthenticationService authenticationService,
            SessionLifecycleManager sessionLifecycleManager,
            Duration timeout
    ) {

        this.authenticationService =
                Objects.requireNonNull(authenticationService);

        this.sessionLifecycleManager =
                Objects.requireNonNull(sessionLifecycleManager);

        this.timeout = Objects.requireNonNull(timeout);

        if (timeout.isNegative() || timeout.isZero()) {

            throw new IllegalArgumentException(
                    "Shutdown timeout must be positive."
            );
        }
    }

    public synchronized boolean isShuttingDown() {

        return shutdownFuture != null;
    }

    public synchronized CompletableFuture<Void> shutdown() {

        if (shutdownFuture != null) {

            return shutdownFuture.copy();
        }

        shutdownFuture = new CompletableFuture<>();

        try {

            // Prevent new authentication requests.

            var pendingAuthentication =
                    authenticationService.prepareShutdown();

            // Invalidate local session and login generation.

            var termination =
                    sessionLifecycleManager.terminate(
                            SessionTerminationReason.APPLICATION_CLOSED
                    );

            // Wait for authentication and session termination.

            CompletableFuture.allOf(
                    pendingAuthentication,
                    termination
            ).handle((ignored, error) -> error)
                    .thenCompose(previousError -> {

                        return authenticationService
                                .awaitPendingRevocations()
                                .handle((ignored, revocationError) -> {

                                    if (previousError != null) {

                                        throw new CompletionException(
                                                unwrap(previousError)
                                        );
                                    }

                                    if (revocationError != null) {

                                        throw new CompletionException(
                                                unwrap(revocationError)
                                        );
                                    }

                                    var result = termination.join();

                                    if (!result.isAcceptableForShutdown()) {

                                        throw new ApiException(
                                                503,
                                                "TOKEN_REVOCATION_UNCONFIRMED",
                                                "Remote session termination could not be confirmed.",
                                                Map.of()
                                        );
                                    }

                                    return (Void) null;
                                });

                    }).orTimeout(
                            timeout.toMillis(),
                            TimeUnit.MILLISECONDS
                    ).whenComplete((ignored, error) -> {

                        if (error == null) {

                            shutdownFuture.complete(null);

                        } else {

                            // Preserve the original exception.

                            shutdownFuture.completeExceptionally(
                                    unwrap(error)
                            );
                        }
                    });

        } catch (RuntimeException exception) {

            shutdownFuture.completeExceptionally(
                    unwrap(exception)
            );
        }

        return shutdownFuture.copy();
    }

    private static Throwable unwrap(Throwable error) {

        Throwable cause = error;

        while (
                (cause instanceof CompletionException
                || cause instanceof ExecutionException)
                && cause.getCause() != null
        ) {

            cause = cause.getCause();
        }

        return cause;
    }

}
