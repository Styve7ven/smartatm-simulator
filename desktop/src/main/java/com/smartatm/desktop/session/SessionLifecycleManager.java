/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.session;

import com.smartatm.desktop.service.AuthenticationService;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 *
 * @author styve-ndabo
 */
public final class SessionLifecycleManager {

    private final AuthenticationService authenticationService;

    private final Runnable ejectCard;

    private CompletableFuture<SessionTerminationResult>
            terminationFuture;

    public SessionLifecycleManager(
            AuthenticationService authenticationService,
            Runnable ejectCard
    ) {

        this.authenticationService =
                Objects.requireNonNull(authenticationService);

        this.ejectCard =
                Objects.requireNonNull(ejectCard);
    }

    public synchronized boolean isTerminating() {

        return terminationFuture != null
                && !terminationFuture.isDone();
    }

    public synchronized
            CompletableFuture<SessionTerminationResult>
            terminate(SessionTerminationReason reason) {

        Objects.requireNonNull(reason);

        if (isTerminating()) {

            return terminationFuture.copy();
        }

        CompletableFuture<SessionTerminationResult>
                operation = new CompletableFuture<>();

        terminationFuture = operation;

        try {

            var logoutFuture =
                    authenticationService.logoutWithStatus();

            ejectCard.run();

            logoutFuture.whenComplete((status, error) -> {

                TokenRevocationStatus result =
                        error == null
                        ? status
                        : TokenRevocationStatus.UNCONFIRMED;

                operation.complete(
                        new SessionTerminationResult(
                                reason,
                                result
                        )
                );
            });

        } catch (RuntimeException exception) {

            operation.completeExceptionally(exception);
        }

        return operation.copy();
    }
}
