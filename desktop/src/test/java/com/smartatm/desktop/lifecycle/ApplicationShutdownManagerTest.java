/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.lifecycle;

import com.smartatm.desktop.dto.AtmDto;
import com.smartatm.desktop.dto.CardDto;
import com.smartatm.desktop.dto.CustomerDto;
import com.smartatm.desktop.dto.LoginResponse;
import com.smartatm.desktop.dto.SessionDto;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.service.AuthenticationService;
import com.smartatm.desktop.session.SessionManager;
import com.smartatm.desktop.session.SessionLifecycleManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class ApplicationShutdownManagerTest {

    private SessionManager sessionManager;

    private AuthenticationService authenticationService;

    private ApplicationShutdownManager shutdownManager;

    private AtomicInteger ejections;

    private void openDemoSession() {

        var now = OffsetDateTime.now();

        sessionManager.open(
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

    @BeforeEach
    void setUp() {

        sessionManager = new SessionManager();

        ejections = new AtomicInteger();

        ApiClient apiClient = new ApiClient(
                "http://127.0.0.1:1/api/v1/"
        );

        authenticationService =
                new AuthenticationService(
                        apiClient,
                        sessionManager
                );

        SessionLifecycleManager lifecycle =
                new SessionLifecycleManager(
                        authenticationService,
                        ejections::incrementAndGet
                );

        shutdownManager =
                new ApplicationShutdownManager(
                        authenticationService,
                        lifecycle,
                        Duration.ofSeconds(2)
                );
    }

    @Test
    void applicationIsNotInitiallyShuttingDown() {

        assertFalse(
                shutdownManager.isShuttingDown()
        );
    }

    @Test
    void shutdownWithoutSessionCompletes()
            throws Exception {

        shutdownManager.shutdown()
                .get(3, TimeUnit.SECONDS);

        assertTrue(
                shutdownManager.isShuttingDown()
        );

        assertTrue(
                sessionManager.current().isEmpty()
        );

        assertEquals(1, ejections.get());
    }

    @Test
    void repeatedShutdownDoesNotEjectCardTwice()
            throws Exception {

        shutdownManager.shutdown()
                .get(3, TimeUnit.SECONDS);

        shutdownManager.shutdown()
                .get(3, TimeUnit.SECONDS);

        assertEquals(1, ejections.get());
    }

    @Test
    void shutdownPreventsNewAuthentication()
            throws Exception {

        shutdownManager.shutdown()
                .get(3, TimeUnit.SECONDS);

        var future = authenticationService.login(
                "9999000000000001",
                "1234"
        );

        ExecutionException exception = assertThrows(
                ExecutionException.class,
                () -> future.get(3, TimeUnit.SECONDS)
        );

        assertInstanceOf(
                IllegalStateException.class,
                exception.getCause()
        );
    }

    @Test
    void shutdownInvalidatesPreviousGeneration()
            throws Exception {

        long generation =
                sessionManager.generation();

        shutdownManager.shutdown()
                .get(3, TimeUnit.SECONDS);

        assertNotEquals(
                generation,
                sessionManager.generation()
        );
    }

    @Test
    void shutdownKeepsLocalSessionUnauthenticated()
            throws Exception {

        shutdownManager.shutdown()
                .get(3, TimeUnit.SECONDS);

        assertFalse(
                sessionManager.isAuthenticated()
        );

        assertEquals(
                0,
                sessionManager.remainingSeconds()
        );
    }

    @Test
    void offlineShutdownStillClearsLocalSession()
            throws Exception {

        openDemoSession();

        assertThrows(
                ExecutionException.class,
                () -> shutdownManager.shutdown()
                        .get(3, TimeUnit.SECONDS)
        );

        assertTrue(sessionManager.current().isEmpty());

        assertFalse(sessionManager.isAuthenticated());

        assertEquals(1, ejections.get());
    }

    @Test
    void shutdownReportsPreviouslyFailedRevocation()
            throws Exception {

        openDemoSession();

        authenticationService.logoutWithStatus()
                .get(3, TimeUnit.SECONDS);

        var exception = assertThrows(
                ExecutionException.class,
                () -> shutdownManager.shutdown()
                        .get(3, TimeUnit.SECONDS)
        );

        var error = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(
                "TOKEN_REVOCATION_UNCONFIRMED",
                error.getCode()
        );

        assertTrue(sessionManager.current().isEmpty());

        assertTrue(shutdownManager.isShuttingDown());
    }
}
