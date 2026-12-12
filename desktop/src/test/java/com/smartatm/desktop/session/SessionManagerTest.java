/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.session;

import com.smartatm.desktop.dto.*;
import com.smartatm.desktop.exception.ApiException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class SessionManagerTest {

    private AtomicLong clock;
    private SessionManager manager;

    @BeforeEach
    void setUp() {

        clock = new AtomicLong(0);

        manager = new SessionManager(clock::get);
    }

    private void advance(long seconds) {

        clock.addAndGet(
                TimeUnit.SECONDS.toNanos(seconds)
        );
    }

    private LoginResponse demoLogin() {

        OffsetDateTime now = OffsetDateTime.parse(
                "2026-12-05T10:00:00Z"
        );

        return new LoginResponse(
                "demo-token",
                "Bearer",

                new SessionDto(
                        "demo-session",
                        "ACTIVE",
                        now,
                        now.plusMinutes(10),
                        600,
                        120,
                        120
                ),

                new CustomerDto(
                        "CUS-000001",
                        "Demo",
                        "Customer",
                        "Demo Customer"
                ),

                new CardDto(
                        "**** **** **** 0001",
                        "DEMO CUSTOMER",
                        "12/29",
                        "ACTIVE"
                ),

                new AtmDto(
                        "ATM-001",
                        "Smart Bank",
                        "Goma",
                        "ACTIVE",
                        true,
                        List.of("USD", "CDF")
                ),

                List.of(
                        new AccountDto(
                                1,
                                "****0001",
                                "CURRENT",
                                "USD",
                                new BigDecimal("2500.00"),
                                "$2,500.00",
                                "ACTIVE",
                                true
                        )
                )
        );
    }

    @Test
    void initialSessionIsEmpty() {

        assertTrue(manager.current().isEmpty());

        assertFalse(manager.isAuthenticated());
    }

    @Test
    void loginOpensSession() {

        manager.open(demoLogin());

        assertTrue(manager.isAuthenticated());

        assertEquals(
                "demo-token",
                manager.requireSession().token()
        );
    }

    @Test
    void initialLifetimeIsCorrect() {

        manager.open(demoLogin());

        assertEquals(600, manager.remainingSeconds());

        assertEquals(120, manager.idleRemainingSeconds());
    }

    @Test
    void remainingTimeDecreases() {

        manager.open(demoLogin());

        advance(30);

        assertEquals(570, manager.remainingSeconds());

        assertEquals(90, manager.idleRemainingSeconds());
    }

    @Test
    void idleTimeoutInvalidatesSession() {

        manager.open(demoLogin());

        advance(120);

        assertTrue(manager.isIdleExpired());

        assertFalse(manager.isAuthenticated());
    }

    @Test
    void absoluteExpirationInvalidatesSession() {

        manager.open(demoLogin());

        advance(600);

        assertTrue(manager.isExpired());

        assertFalse(manager.isAuthenticated());
    }

    @Test
    void expiredSessionCannotBeRequired() {

        manager.open(demoLogin());

        advance(121);

        ApiException exception = assertThrows(
                ApiException.class,
                manager::requireSession
        );

        assertEquals(
                "SESSION_TIMEOUT",
                exception.getCode()
        );
    }

    @Test
    void clearRemovesSession() {

        manager.open(demoLogin());

        manager.clear();

        assertTrue(manager.current().isEmpty());

        assertFalse(manager.isAuthenticated());

        assertEquals(0, manager.remainingSeconds());
    }

    @Test
    void oldSessionCannotClearNewSession() {

        BankingSession oldSession =
                manager.open(demoLogin());

        BankingSession newSession =
                manager.open(demoLogin());

        assertFalse(
                manager.clearIfCurrent(oldSession)
        );

        assertSame(
                newSession,
                manager.requireSession()
        );
    }

    @Test
    void defaultAccountCanBeRetrieved() {

        BankingSession session =
                manager.open(demoLogin());

        assertEquals(
                "USD",
                session.defaultAccount()
                        .orElseThrow()
                        .currency()
        );
    }

    @Test
    void sessionRefreshUpdatesIdleDeadline() {

        BankingSession current =
                manager.open(demoLogin());

        advance(90);

        SessionDto original = current.session();

        SessionResponse refreshed = new SessionResponse(

                new SessionDto(
                        original.uuid(),
                        "ACTIVE",
                        original.startedAt(),
                        original.expiresAt(),
                        510,
                        120,
                        120
                ),

                current.customer(),
                current.card(),
                current.terminal(),
                current.accounts()
        );

        assertTrue(
                manager.refresh(current, refreshed)
        );

        assertEquals(510, manager.remainingSeconds());

        assertEquals(120, manager.idleRemainingSeconds());
    }

    @Test
    void refreshCannotExtendAbsoluteLifetime() {

        BankingSession current =
                manager.open(demoLogin());

        advance(90);

        SessionResponse refreshed = new SessionResponse(
                current.session(),
                current.customer(),
                current.card(),
                current.terminal(),
                current.accounts()
        );

        assertTrue(
                manager.refresh(current, refreshed)
        );

        assertEquals(510, manager.remainingSeconds());
    }

    @Test
    void tokenIsNotExposedInToString() {

        BankingSession session =
                manager.open(demoLogin());

        assertFalse(
                session.toString().contains("demo-token")
        );
    }

    @Test
    void generationChangesWhenSessionIsCleared() {

        long previous = manager.generation();

        manager.clear();

        assertNotEquals(
                previous,
                manager.generation()
        );
    }

    @Test
    void matchingGenerationCanOpenSession() {

        long generation = manager.generation();

        var result = manager.openIfGeneration(
                generation,
                demoLogin()
        );

        assertTrue(result.isPresent());

        assertTrue(manager.isAuthenticated());
    }

    @Test
    void staleGenerationCannotOpenSession() {

        long generation = manager.generation();

        manager.clear();

        var result = manager.openIfGeneration(
                generation,
                demoLogin()
        );

        assertTrue(result.isEmpty());

        assertTrue(manager.current().isEmpty());

        assertFalse(manager.isAuthenticated());
    }

    @Test
    void conditionalOpenCannotReplaceActiveSession() {

        BankingSession existing =
                manager.open(demoLogin());

        var result = manager.openIfGeneration(
                manager.generation(),
                demoLogin()
        );

        assertTrue(result.isEmpty());

        assertSame(
                existing,
                manager.requireSession()
        );
    }

    @Test
    void detachReturnsSessionAndClearsLocalState() {

        BankingSession existing =
                manager.open(demoLogin());

        var detached = manager.detach();

        assertSame(
                existing,
                detached.orElseThrow()
        );

        assertTrue(manager.current().isEmpty());

        assertFalse(manager.isAuthenticated());
    }

    @Test
    void repeatedDetachCannotReturnSameToken() {

        manager.open(demoLogin());

        assertTrue(manager.detach().isPresent());

        assertTrue(manager.detach().isEmpty());
    }

    @Test
    void detachInvalidatesPendingAuthentication() {

        long generation = manager.generation();

        manager.detach();

        assertTrue(
                manager.openIfGeneration(
                        generation,
                        demoLogin()
                ).isEmpty()
        );
    }

    @Test
    void refreshCannotReviveIdleExpiredSession() {

        BankingSession current =
                manager.open(demoLogin());

        advance(121);

        SessionResponse response =
                new SessionResponse(
                        current.session(),
                        current.customer(),
                        current.card(),
                        current.terminal(),
                        current.accounts()
                );

        assertFalse(
                manager.refresh(current, response)
        );

        assertFalse(manager.isAuthenticated());

        assertTrue(manager.isIdleExpired());
    }

    private com.smartatm.desktop.dto.LoginResponse
        conditionalDetachFixture(String token) {

        var now = java.time.OffsetDateTime.now();

        return new com.smartatm.desktop.dto.LoginResponse(
                token,
                "Bearer",

                new com.smartatm.desktop.dto.SessionDto(
                        "conditional-detach-session",
                        "ACTIVE",
                        now,
                        now.plusMinutes(10),
                        600,
                        120,
                        120
                ),

                new com.smartatm.desktop.dto.CustomerDto(
                        "CUS-000001",
                        "Demo",
                        "Customer",
                        "Demo Customer"
                ),

                new com.smartatm.desktop.dto.CardDto(
                        "**** **** **** 0001",
                        "DEMO CUSTOMER",
                        "12/29",
                        "ACTIVE"
                ),

                new com.smartatm.desktop.dto.AtmDto(
                        "ATM-001",
                        "Smart Bank",
                        "Goma",
                        "ACTIVE",
                        true,
                        java.util.List.of("USD", "CDF")
                ),

                java.util.List.of()
        );
    }

    @Test
    void conditionalDetachRemovesMatchingSession() {

        SessionManager manager = new SessionManager();

        BankingSession session = manager.open(
                conditionalDetachFixture("matching-token")
        );

        var detached = manager.detachIfCurrent(session);

        assertTrue(detached.isPresent());

        assertSame(session, detached.orElseThrow());

        assertTrue(manager.current().isEmpty());
    }

    @Test
    void conditionalDetachPreservesNewSession() {

        SessionManager manager = new SessionManager();

        BankingSession previous = manager.open(
                conditionalDetachFixture("previous-token")
        );

        BankingSession current = manager.open(
                conditionalDetachFixture("current-token")
        );

        long generation = manager.generation();

        assertTrue(
                manager.detachIfCurrent(previous).isEmpty()
        );

        assertTrue(manager.isCurrent(current));

        assertEquals(generation, manager.generation());
    }

    @Test
    void conditionalDetachRejectsNull() {

        SessionManager manager = new SessionManager();

        BankingSession current = manager.open(
                conditionalDetachFixture("current-token")
        );

        assertTrue(
                manager.detachIfCurrent(null).isEmpty()
        );

        assertTrue(manager.isCurrent(current));
    }

    @Test
    void conditionalDetachInvalidatesGeneration() {

        SessionManager manager = new SessionManager();

        BankingSession session = manager.open(
                conditionalDetachFixture("demo-token")
        );

        long generation = manager.generation();

        manager.detachIfCurrent(session);

        assertNotEquals(
                generation,
                manager.generation()
        );

        assertFalse(manager.isAuthenticated());
    }
    
    
    private SessionResponse refreshResponse(
            BankingSession session
    ) {

        return new SessionResponse(
                session.session(),
                session.customer(),
                session.card(),
                session.terminal(),
                session.accounts()
        );
    }

    private void assertSessionError(
            String expectedCode,
            Runnable operation
    ) {

        ApiException exception = assertThrows(
                ApiException.class,
                operation::run
        );

        assertEquals(expectedCode, exception.getCode());
    }

    @Test
    void currentValidSessionIsAccepted() {

        BankingSession current = manager.open(demoLogin());

        assertSame(
                current,
                manager.requireCurrentSession(current)
        );
    }

    @Test
    void oldSessionIsRejected() {

        BankingSession previous = manager.open(demoLogin());

        BankingSession current = manager.open(demoLogin());

        assertSessionError(
                "SESSION_CHANGED",
                () -> manager.requireCurrentSession(previous)
        );

        assertSame(current, manager.requireSession());
    }

    @Test
    void nullExpectedSessionIsRejected() {

        BankingSession current = manager.open(demoLogin());

        assertSessionError(
                "SESSION_CHANGED",
                () -> manager.requireCurrentSession(null)
        );

        assertSame(current, manager.requireSession());
    }

    @Test
    void expiredCurrentSessionIsRejected() {

        BankingSession current = manager.open(demoLogin());

        advance(600);

        assertSessionError(
                "SESSION_EXPIRED",
                () -> manager.requireCurrentSession(current)
        );
    }

    @Test
    void idleExpiredCurrentSessionIsRejected() {

        BankingSession current = manager.open(demoLogin());

        advance(120);

        assertSessionError(
                "SESSION_TIMEOUT",
                () -> manager.requireCurrentSession(current)
        );
    }

    @Test
    void refreshCurrentSessionReturnsUpdatedSession() {

        BankingSession current = manager.open(demoLogin());

        advance(30);

        BankingSession updated =
                manager.refreshCurrentSession(
                        current,
                        refreshResponse(current)
                );

        assertNotSame(current, updated);

        assertSame(updated, manager.requireSession());

        assertEquals(570, manager.remainingSeconds());

        assertEquals(120, manager.idleRemainingSeconds());
    }

    @Test
    void refreshCannotRestoreExpiredSession() {

        BankingSession current = manager.open(demoLogin());

        advance(600);

        assertSessionError(
                "SESSION_EXPIRED",
                () -> manager.refreshCurrentSession(
                        current,
                        refreshResponse(current)
                )
        );

        assertFalse(manager.isAuthenticated());
    }

    @Test
    void refreshCannotChangeCustomerIdentity() {

        BankingSession current = manager.open(demoLogin());

        SessionResponse response = new SessionResponse(
                current.session(),
                new CustomerDto(
                        "CUS-000002",
                        "Another",
                        "Customer",
                        "Another Customer"
                ),
                current.card(),
                current.terminal(),
                current.accounts()
        );

        assertSessionError(
                "INVALID_BANKING_DATA",
                () -> manager.refreshCurrentSession(
                        current,
                        response
                )
        );

        assertSame(current, manager.requireSession());
    }

    @Test
    void refreshCannotChangeTerminalIdentity() {

        BankingSession current = manager.open(demoLogin());

        SessionResponse response = new SessionResponse(
                current.session(),
                current.customer(),
                current.card(),
                new AtmDto(
                        "ATM-002",
                        "Smart Bank",
                        "Goma",
                        "ACTIVE",
                        true,
                        List.of("USD", "CDF")
                ),
                current.accounts()
        );

        assertSessionError(
                "INVALID_BANKING_DATA",
                () -> manager.refreshCurrentSession(
                        current,
                        response
                )
        );

        assertSame(current, manager.requireSession());
    }

    @Test
    void refreshCannotChangeCardIdentity() {

        BankingSession current = manager.open(demoLogin());

        SessionResponse response = new SessionResponse(
                current.session(),
                current.customer(),
                new CardDto(
                        "**** **** **** 0002",
                        "DEMO CUSTOMER",
                        "12/29",
                        "ACTIVE"
                ),
                current.terminal(),
                current.accounts()
        );

        assertSessionError(
                "INVALID_BANKING_DATA",
                () -> manager.refreshCurrentSession(
                        current,
                        response
                )
        );

        assertSame(current, manager.requireSession());
    }

}
