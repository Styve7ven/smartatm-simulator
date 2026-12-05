/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.session;

import com.smartatm.desktop.dto.LoginResponse;
import com.smartatm.desktop.dto.SessionResponse;
import com.smartatm.desktop.exception.ApiException;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 *
 * @author styve-ndabo
 */
public final class SessionManager {

    private final LongSupplier nanoTime;

    private BankingSession currentSession;

    private long absoluteDeadline;
    private long idleDeadline;

    public SessionManager() {
        this(System::nanoTime);
    }

    public SessionManager(LongSupplier nanoTime) {
        this.nanoTime = Objects.requireNonNull(nanoTime);
    }

    public synchronized BankingSession open(
            LoginResponse response
    ) {

        BankingSession session =
                BankingSession.fromLogin(response);

        currentSession = session;

        updateDeadlines(session);

        return session;
    }

    public synchronized boolean refresh(
            BankingSession expected,
            SessionResponse response
    ) {

        if (currentSession != expected) {
            return false;
        }

        BankingSession updated =
                currentSession.refreshed(response);

        long previousAbsoluteDeadline =
                absoluteDeadline;

        currentSession = updated;

        updateDeadlines(updated);

        // A refresh must never extend absolute lifetime.
        absoluteDeadline = Math.min(
                previousAbsoluteDeadline,
                absoluteDeadline
        );

        return true;
    }

    private void updateDeadlines(
            BankingSession session
    ) {

        long now = nanoTime.getAsLong();

        absoluteDeadline = now
                + TimeUnit.SECONDS.toNanos(
                        Math.max(
                                0,
                                session.session().expiresIn()
                        )
                );

        idleDeadline = now
                + TimeUnit.SECONDS.toNanos(
                        Math.max(
                                0,
                                session.session().idleExpiresIn()
                        )
                );
    }

    public synchronized Optional<BankingSession> current() {
        return Optional.ofNullable(currentSession);
    }

    public synchronized boolean isAuthenticated() {

        return currentSession != null
                && "ACTIVE".equals(
                        currentSession.session().status()
                )
                && !isExpired()
                && !isIdleExpired();
    }

    public synchronized boolean isExpired() {

        return currentSession != null
                && absoluteDeadline - nanoTime.getAsLong() <= 0;
    }

    public synchronized boolean isIdleExpired() {

        return currentSession != null
                && idleDeadline - nanoTime.getAsLong() <= 0;
    }

    public synchronized long remainingSeconds() {

        if (currentSession == null) {
            return 0;
        }

        return secondsRemaining(absoluteDeadline);
    }

    public synchronized long idleRemainingSeconds() {

        if (currentSession == null) {
            return 0;
        }

        return secondsRemaining(idleDeadline);
    }

    private long secondsRemaining(long deadline) {

        long remaining = Math.max(
                0,
                deadline - nanoTime.getAsLong()
        );

        return TimeUnit.NANOSECONDS.toSeconds(remaining);
    }

    public synchronized BankingSession requireSession() {

        if (!isAuthenticated()) {

            String code = isExpired()
                    ? "SESSION_EXPIRED"
                    : isIdleExpired()
                            ? "SESSION_TIMEOUT"
                            : "UNAUTHENTICATED";

            throw new ApiException(
                    401,
                    code,
                    "No valid banking session.",
                    java.util.Map.of()
            );
        }

        return currentSession;
    }

    public synchronized boolean clearIfCurrent(
            BankingSession expected
    ) {

        if (currentSession != expected) {
            return false;
        }

        clear();

        return true;
    }

    public synchronized void clear() {

        currentSession = null;

        absoluteDeadline = 0;
        idleDeadline = 0;
    }
}
