/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.session;

import com.smartatm.desktop.dto.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class SessionMonitorTest {

    private AtomicLong clock;

    private SessionManager manager;

    private SessionMonitor monitor;

    private AtomicReference<SessionSnapshot> update;

    private AtomicReference<SessionTerminationReason>
            termination;

    @BeforeEach
    void setUp() {

        clock = new AtomicLong(0);

        manager = new SessionManager(clock::get);

        monitor = new SessionMonitor(
                manager,
                Duration.ofSeconds(30)
        );

        update = new AtomicReference<>();

        termination = new AtomicReference<>();
    }

    private void advance(long seconds) {

        clock.addAndGet(
                TimeUnit.SECONDS.toNanos(seconds)
        );
    }

    private void tick(boolean protectedScreen) {

        monitor.tick(
                protectedScreen,
                update::set,
                termination::set
        );
    }

    private void openSession() {

        OffsetDateTime now = OffsetDateTime.parse(
                "2026-12-07T09:00:00Z"
        );

        manager.open(
                new LoginResponse(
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

                        List.of()
                )
        );
    }

    @Test
    void monitorIsInitiallyStopped() {

        assertFalse(monitor.isRunning());
    }

    @Test
    void stoppedMonitorDoesNotEmitEvents() {

        openSession();

        tick(true);

        assertNull(update.get());

        assertNull(termination.get());
    }

    @Test
    void publicScreenDoesNotRequireSession() {

        monitor.start();

        tick(false);

        assertNull(update.get());

        assertNull(termination.get());
    }

    @Test
    void activeSessionProducesSnapshot() {

        openSession();

        monitor.start();

        tick(true);

        assertNotNull(update.get());

        assertTrue(update.get().authenticated());

        assertEquals(
                600,
                update.get().remainingSeconds()
        );

        assertEquals(
                120,
                update.get().idleRemainingSeconds()
        );

        assertNull(termination.get());
    }

    @Test
    void warningIsInactiveBeforeThreshold() {

        openSession();

        monitor.start();

        advance(89);

        tick(true);

        assertFalse(
                monitor.isWarning(update.get())
        );
    }

    @Test
    void warningStartsAtThirtySeconds() {

        openSession();

        monitor.start();

        advance(90);

        tick(true);

        assertTrue(
                monitor.isWarning(update.get())
        );
    }

    @Test
    void inactivityTriggersTermination() {

        openSession();

        monitor.start();

        advance(120);

        tick(true);

        assertEquals(
                SessionTerminationReason.INACTIVITY_TIMEOUT,
                termination.get()
        );

        assertNull(update.get());
    }

    @Test
    void absoluteExpirationHasPriority() {

        openSession();

        monitor.start();

        advance(600);

        tick(true);

        assertEquals(
                SessionTerminationReason.SESSION_EXPIRED,
                termination.get()
        );
    }

    @Test
    void clearedSessionIsDetectedOnProtectedScreen() {

        openSession();

        monitor.start();

        manager.clear();

        tick(true);

        assertEquals(
                SessionTerminationReason.SESSION_INVALID,
                termination.get()
        );
    }

    @Test
    void stoppingMonitorPreventsFurtherEvents() {

        openSession();

        monitor.start();

        monitor.stop();

        advance(600);

        tick(true);

        assertNull(update.get());

        assertNull(termination.get());

        assertFalse(monitor.isRunning());
    }

    @Test
    void snapshotDoesNotExposeToken() {

        openSession();

        assertFalse(
                manager.snapshot()
                        .toString()
                        .contains("demo-token")
        );
    }

    @Test
    void monitoringDoesNotExtendIdleDeadline() {

        openSession();

        monitor.start();

        advance(30);

        tick(true);

        assertEquals(
                90,
                update.get().idleRemainingSeconds()
        );

        advance(30);

        tick(true);

        assertEquals(
                60,
                update.get().idleRemainingSeconds()
        );
    }
}