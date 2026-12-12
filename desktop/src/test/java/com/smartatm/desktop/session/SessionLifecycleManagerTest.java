/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.session;

import com.smartatm.desktop.dto.*;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.service.AuthenticationService;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.*;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class SessionLifecycleManagerTest {

    private HttpServer server;

    private SessionManager sessionManager;

    private SessionLifecycleManager lifecycle;

    private AtomicInteger logoutRequests;

    private AtomicInteger ejections;

    private CountDownLatch releaseResponse;

    private volatile int responseStatus;

    @BeforeEach
    void setUp() throws Exception {

        logoutRequests = new AtomicInteger();

        ejections = new AtomicInteger();

        releaseResponse = new CountDownLatch(1);

        responseStatus = 200;

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.createContext(
                "/api/v1/auth/logout",
                exchange -> {

                    logoutRequests.incrementAndGet();

                    try {

                        releaseResponse.await(
                                5,
                                TimeUnit.SECONDS
                        );

                        String json = responseStatus == 200
                                ? """
                                  {
                                    "success": true,
                                    "code": "LOGOUT_SUCCESS",
                                    "message": "Logged out",
                                    "data": {
                                      "session_uuid": "demo-session"
                                    }
                                  }
                                  """
                                : """
                                  {
                                    "success": false,
                                    "code": "INTERNAL_ERROR",
                                    "message": "Server error"
                                  }
                                  """;

                        byte[] body = json.getBytes(
                                StandardCharsets.UTF_8
                        );

                        exchange.getResponseHeaders().set(
                                "Content-Type",
                                "application/json"
                        );

                        exchange.sendResponseHeaders(
                                responseStatus,
                                body.length
                        );

                        exchange.getResponseBody().write(body);

                    } catch (InterruptedException exception) {

                        Thread.currentThread().interrupt();

                    } finally {

                        exchange.close();
                    }
                }
        );

        server.start();

        ApiClient apiClient = new ApiClient(
                "http://127.0.0.1:"
                + server.getAddress().getPort()
                + "/api/v1/"
        );

        sessionManager = new SessionManager();

        AuthenticationService authenticationService =
                new AuthenticationService(
                        apiClient,
                        sessionManager
                );

        lifecycle = new SessionLifecycleManager(
                authenticationService,
                ejections::incrementAndGet
        );
    }

    @AfterEach
    void tearDown() {

        releaseResponse.countDown();

        server.stop(0);
    }

    private void openSession() {

        OffsetDateTime now = OffsetDateTime.now();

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

    @Test
    void terminationClearsLocalSessionImmediately()
            throws Exception {

        openSession();

        var future = lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        );

        assertTrue(sessionManager.current().isEmpty());

        assertFalse(sessionManager.isAuthenticated());

        assertEquals(1, ejections.get());

        assertTrue(lifecycle.isTerminating());

        releaseResponse.countDown();

        assertTrue(
                future.get(5, TimeUnit.SECONDS)
                        .remoteRevocationConfirmed()
        );
    }

    @Test
    void concurrentTerminationSendsOnlyOneLogout()
            throws Exception {

        openSession();

        var first = lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        );

        var second = lifecycle.terminate(
                SessionTerminationReason.APPLICATION_CLOSED
        );

        releaseResponse.countDown();

        assertEquals(
                first.get(5, TimeUnit.SECONDS),
                second.get(5, TimeUnit.SECONDS)
        );

        assertEquals(1, logoutRequests.get());

        assertEquals(1, ejections.get());
    }

    @Test
    void terminationPreservesOriginalReason()
            throws Exception {

        openSession();

        var future = lifecycle.terminate(
                SessionTerminationReason.INACTIVITY_TIMEOUT
        );

        releaseResponse.countDown();

        assertEquals(
                SessionTerminationReason.INACTIVITY_TIMEOUT,
                future.get(5, TimeUnit.SECONDS).reason()
        );
    }

    @Test
    void remoteFailureDoesNotRestoreLocalSession()
            throws Exception {

        openSession();

        responseStatus = 500;

        var future = lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        );

        releaseResponse.countDown();

        var result = future.get(
                5,
                TimeUnit.SECONDS
        );

        assertFalse(
                result.remoteRevocationConfirmed()
        );

        assertTrue(sessionManager.current().isEmpty());

        assertFalse(sessionManager.isAuthenticated());

        assertFalse(lifecycle.isTerminating());
    }

    @Test
    void terminationWithoutSessionDoesNotCallApi()
            throws Exception {

        lifecycle.terminate(
                SessionTerminationReason.CARD_EJECTED
        ).get(5, TimeUnit.SECONDS);

        assertEquals(0, logoutRequests.get());

        assertEquals(1, ejections.get());

        assertFalse(lifecycle.isTerminating());
    }

    @Test
    void callerCannotCancelInternalTermination()
            throws Exception {

        openSession();

        var first = lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        );

        assertTrue(first.cancel(false));

        assertTrue(lifecycle.isTerminating());

        var second = lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        );

        releaseResponse.countDown();

        assertTrue(
                second.get(5, TimeUnit.SECONDS)
                        .remoteRevocationConfirmed()
        );

        assertEquals(1, logoutRequests.get());
    }

    @Test
    void completedTerminationAllowsAnotherSession()
            throws Exception {

        releaseResponse.countDown();

        openSession();

        lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        ).get(5, TimeUnit.SECONDS);

        openSession();

        lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        ).get(5, TimeUnit.SECONDS);

        assertEquals(2, logoutRequests.get());

        assertEquals(2, ejections.get());

        assertTrue(sessionManager.current().isEmpty());
    }

    @Test
    void terminationReportsConfirmedRevocation()
            throws Exception {

        openSession();

        releaseResponse.countDown();

        var result = lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        ).get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.CONFIRMED,
                result.revocationStatus()
        );

        assertTrue(result.remoteRevocationConfirmed());

        assertTrue(result.isAcceptableForShutdown());
    }

    @Test
    void terminationWithoutSessionReportsNotRequired()
            throws Exception {

        var result = lifecycle.terminate(
                SessionTerminationReason.CARD_EJECTED
        ).get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.NOT_REQUIRED,
                result.revocationStatus()
        );

        assertFalse(result.remoteRevocationConfirmed());

        assertTrue(result.isAcceptableForShutdown());

        assertEquals(0, logoutRequests.get());
    }

    @Test
    void unauthorizedTokenIsNotReportedAsConfirmed()
            throws Exception {

        openSession();

        responseStatus = 401;

        releaseResponse.countDown();

        var result = lifecycle.terminate(
                SessionTerminationReason.SESSION_EXPIRED
        ).get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.ALREADY_UNUSABLE,
                result.revocationStatus()
        );

        assertFalse(result.remoteRevocationConfirmed());

        assertTrue(result.isAcceptableForShutdown());

        assertTrue(sessionManager.current().isEmpty());
    }

    @Test
    void unconfirmedRevocationIsNotAcceptableForShutdown()
            throws Exception {

        openSession();

        responseStatus = 500;

        releaseResponse.countDown();

        var result = lifecycle.terminate(
                SessionTerminationReason.USER_LOGOUT
        ).get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.UNCONFIRMED,
                result.revocationStatus()
        );

        assertFalse(result.remoteRevocationConfirmed());

        assertFalse(result.isAcceptableForShutdown());

        assertTrue(sessionManager.current().isEmpty());
    }
}
