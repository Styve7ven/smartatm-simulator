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
}
