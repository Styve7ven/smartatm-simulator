/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.service;

import com.smartatm.desktop.dto.*;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionManager;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

import com.smartatm.desktop.session.TokenRevocationStatus;
import com.smartatm.desktop.lifecycle.ApplicationShutdownManager;
import com.smartatm.desktop.session.SessionLifecycleManager;


import java.time.Duration;

/**
 *
 * @author styve-ndabo
 */
class AuthenticationServiceTest {

    private HttpServer server;

    private ExecutorService executor;

    private SessionManager sessionManager;

    private AuthenticationService authenticationService;
    
    private volatile String loginResponseBody;

    private CountDownLatch loginReceived;

    private CountDownLatch releaseLogin;

    private AtomicInteger logoutRequests;

    private AtomicReference<String> revokedAuthorization;

    private volatile int logoutStatus;

    private CountDownLatch logoutReceived;

    private CountDownLatch releaseLogout;

    @BeforeEach
    void setUp() throws Exception {

        loginReceived = new CountDownLatch(1);

        releaseLogin = new CountDownLatch(1);

        logoutRequests = new AtomicInteger();

        revokedAuthorization = new AtomicReference<>();

        logoutReceived = new CountDownLatch(1);

        releaseLogout = new CountDownLatch(0);

        logoutStatus = 200;
        
        loginResponseBody = loginJson();



        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        executor = Executors.newCachedThreadPool();

        server.setExecutor(executor);

        server.createContext(
                "/api/v1/auth/login",
                exchange -> {

                    try {

                        loginReceived.countDown();

                        if (!releaseLogin.await(
                                5,
                                TimeUnit.SECONDS
                        )) {

                            respond(
                                    exchange,
                                    500,
                                    """
                                    {
                                      "success": false,
                                      "code": "INTERNAL_ERROR"
                                    }
                                    """
                            );

                            return;
                        }

                        respond(
                                exchange,
                                200,
                                loginResponseBody
                        );

                    } catch (InterruptedException exception) {

                        Thread.currentThread().interrupt();

                    } finally {

                        exchange.close();
                    }
                }
        );

        server.createContext(
                "/api/v1/auth/logout",
                exchange -> {

                    try {

                        logoutRequests.incrementAndGet();

                        revokedAuthorization.set(
                                exchange.getRequestHeaders()
                                        .getFirst("Authorization")
                        );

                        logoutReceived.countDown();

                        try {

                            if (!releaseLogout.await(
                                    5,
                                    TimeUnit.SECONDS
                            )) {

                                respond(
                                        exchange,
                                        500,
                                        """
                                        {
                                          "success": false,
                                          "code": "INTERNAL_ERROR"
                                        }
                                        """
                                );

                                return;
                            }

                        } catch (InterruptedException exception) {

                            Thread.currentThread().interrupt();

                            return;
                        }

                        String json = logoutStatus == 200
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

                        respond(
                                exchange,
                                logoutStatus,
                                json
                        );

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

        authenticationService =
                new AuthenticationService(
                        apiClient,
                        sessionManager
                );
    }

    @AfterEach
    void tearDown() {

        releaseLogin.countDown();

        releaseLogout.countDown();

        server.stop(0);

        executor.shutdownNow();

        sessionManager.clear();
    }

    private static void respond(
            HttpExchange exchange,
            int status,
            String json
    ) throws IOException {

        byte[] body = json.getBytes(
                StandardCharsets.UTF_8
        );

        exchange.getResponseHeaders().set(
                "Content-Type",
                "application/json"
        );

        exchange.sendResponseHeaders(
                status,
                body.length
        );

        exchange.getResponseBody().write(body);
    }

    private CompletableFuture<BankingSession> login() {

        return authenticationService.login(
                "9999000000000001",
                "1234"
        );
    }

    private void awaitLoginRequest()
            throws InterruptedException {

        assertTrue(
                loginReceived.await(
                        5,
                        TimeUnit.SECONDS
                )
        );
    }

    private static String loginJson() {

        return """
               {
                 "success": true,
                 "code": "AUTHENTICATION_SUCCESS",
                 "message": "Authenticated",
                 "data": {
                   "token": "demo-token",
                   "token_type": "Bearer",
                   "session": {
                     "uuid": "demo-session",
                     "status": "ACTIVE",
                     "started_at": "2026-12-11T10:00:00Z",
                     "expires_at": "2026-12-11T10:10:00Z",
                     "expires_in": 600,
                     "idle_timeout": 120,
                     "idle_expires_in": 120
                   },
                   "customer": {
                     "customer_number": "CUS-000001",
                     "first_name": "Demo",
                     "last_name": "Customer",
                     "full_name": "Demo Customer"
                   },
                   "card": {
                     "masked_number": "**** **** **** 0001",
                     "cardholder_name": "DEMO CUSTOMER",
                     "expires_at": "12/29",
                     "status": "ACTIVE"
                   },
                   "terminal": {
                     "code": "ATM-001",
                     "name": "Smart Bank",
                     "location": "Goma",
                     "status": "ACTIVE",
                     "operational": true,
                     "supported_currencies": ["USD", "CDF"]
                   },
                   "accounts": []
                 }
               }
               """;
    }

    private BankingSession openSession(
            String token,
            String uuid
    ) {

        OffsetDateTime now = OffsetDateTime.now();

        return sessionManager.open(
                new LoginResponse(
                        token,
                        "Bearer",

                        new SessionDto(
                                uuid,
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
    void normalAuthenticationOpensSession()
            throws Exception {

        var future = login();

        awaitLoginRequest();

        releaseLogin.countDown();

        BankingSession session =
                future.get(5, TimeUnit.SECONDS);

        assertTrue(
                sessionManager.isCurrent(session)
        );

        assertTrue(
                sessionManager.isAuthenticated()
        );

        assertFalse(
                authenticationService.isAuthenticating()
        );
    }

    @Test
    void cancellingPublicFutureDoesNotBlockAuthentication()
            throws Exception {

        var future = login();

        awaitLoginRequest();

        assertTrue(future.cancel(false));

        var completion =
                authenticationService.prepareShutdown();

        releaseLogin.countDown();

        completion.get(5, TimeUnit.SECONDS);

        assertFalse(
                authenticationService.isAuthenticating()
        );

        assertTrue(future.isCancelled());

        assertTrue(
                sessionManager.isAuthenticated()
        );

        authenticationService.logout()
                .get(5, TimeUnit.SECONDS);
    }

    @Test
    void obsoleteLoginRevokesReturnedToken()
            throws Exception {

        var future = login();

        awaitLoginRequest();

        sessionManager.clear();

        releaseLogin.countDown();

        ExecutionException exception = assertThrows(
                ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS)
        );

        ApiException error = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(
                "AUTHENTICATION_CANCELLED",
                error.getCode()
        );

        assertEquals(1, logoutRequests.get());

        assertEquals(
                "Bearer demo-token",
                revokedAuthorization.get()
        );

        assertTrue(
                sessionManager.current().isEmpty()
        );

        assertFalse(
                authenticationService.isAuthenticating()
        );
    }

    @Test
    void failedObsoleteTokenRevocationIsReported()
            throws Exception {

        logoutStatus = 500;

        var future = login();

        awaitLoginRequest();

        sessionManager.clear();

        releaseLogin.countDown();

        ExecutionException exception = assertThrows(
                ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS)
        );

        ApiException error = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(
                "TOKEN_REVOCATION_UNCONFIRMED",
                error.getCode()
        );

        assertEquals(1, logoutRequests.get());

        assertTrue(
                sessionManager.current().isEmpty()
        );

        assertFalse(
                authenticationService.isAuthenticating()
        );
    }

    @Test
    void shutdownWaitsForObsoleteAuthenticationCleanup()
            throws Exception {

        var future = login();

        awaitLoginRequest();

        var shutdown =
                authenticationService.prepareShutdown();

        authenticationService.logout()
                .get(5, TimeUnit.SECONDS);

        assertFalse(shutdown.isDone());

        releaseLogin.countDown();

        shutdown.get(5, TimeUnit.SECONDS);

        assertThrows(
                ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS)
        );

        assertEquals(1, logoutRequests.get());

        assertTrue(
                sessionManager.current().isEmpty()
        );

        assertFalse(
                authenticationService.isAuthenticating()
        );
    }

    @Test
    void shutdownReportsFailedLateRevocation()
            throws Exception {

        logoutStatus = 500;

        var future = login();

        awaitLoginRequest();

        var shutdown =
                authenticationService.prepareShutdown();

        authenticationService.logout()
                .get(5, TimeUnit.SECONDS);

        releaseLogin.countDown();

        assertThrows(
                ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS)
        );

        ExecutionException exception = assertThrows(
                ExecutionException.class,
                () -> shutdown.get(5, TimeUnit.SECONDS)
        );

        ApiException error = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(
                "TOKEN_REVOCATION_UNCONFIRMED",
                error.getCode()
        );

        assertTrue(
                sessionManager.current().isEmpty()
        );
    }

    @Test
    void conditionalLogoutRevokesMatchingSession()
            throws Exception {

        BankingSession session = openSession(
                "matching-token",
                "matching-session"
        );

        authenticationService.logoutIfCurrent(session)
                .get(5, TimeUnit.SECONDS);

        assertTrue(
                sessionManager.current().isEmpty()
        );

        assertEquals(1, logoutRequests.get());

        assertEquals(
                "Bearer matching-token",
                revokedAuthorization.get()
        );
    }

    @Test
    void conditionalLogoutCannotRevokeNewSession()
            throws Exception {

        BankingSession previous = openSession(
                "previous-token",
                "previous-session"
        );

        BankingSession current = openSession(
                "current-token",
                "current-session"
        );

        authenticationService.logoutIfCurrent(previous)
                .get(5, TimeUnit.SECONDS);

        assertEquals(0, logoutRequests.get());

        assertTrue(
                sessionManager.isCurrent(current)
        );

        assertTrue(
                sessionManager.isAuthenticated()
        );
    }

    @Test
    void conditionalLogoutWithoutSessionDoesNotCallApi()
            throws Exception {

        authenticationService.logoutIfCurrent(null)
                .get(5, TimeUnit.SECONDS);

        assertEquals(0, logoutRequests.get());

        assertTrue(
                sessionManager.current().isEmpty()
        );
    }

    @Test
    void successfulLogoutReturnsConfirmedStatus()
            throws Exception {

        openSession("demo-token", "demo-session");

        var result = authenticationService.logoutWithStatus()
                .get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.CONFIRMED,
                result
        );

        assertEquals(1, logoutRequests.get());

        assertTrue(sessionManager.current().isEmpty());

        assertEquals(
                0,
                authenticationService.pendingRevocationCount()
        );
    }

    @Test
    void unauthorizedLogoutReturnsAlreadyUnusable()
            throws Exception {

        logoutStatus = 401;

        openSession("demo-token", "demo-session");

        var result = authenticationService.logoutWithStatus()
                .get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.ALREADY_UNUSABLE,
                result
        );

        assertTrue(sessionManager.current().isEmpty());
    }

    @Test
    void logoutWithoutSessionReturnsNotRequired()
            throws Exception {

        var result = authenticationService.logoutWithStatus()
                .get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.NOT_REQUIRED,
                result
        );

        assertEquals(0, logoutRequests.get());
    }

    @Test
    void failedLogoutReturnsUnconfirmedStatus()
            throws Exception {

        logoutStatus = 500;

        openSession("demo-token", "demo-session");

        var result = authenticationService.logoutWithStatus()
                .get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.UNCONFIRMED,
                result
        );

        assertTrue(sessionManager.current().isEmpty());

        assertFalse(sessionManager.isAuthenticated());
    }

    @Test
    void failedRevocationRemainsVisibleToShutdown()
            throws Exception {

        logoutStatus = 500;

        openSession("demo-token", "demo-session");

        authenticationService.logoutWithStatus()
                .get(5, TimeUnit.SECONDS);

        var exception = assertThrows(
                ExecutionException.class,
                () -> authenticationService
                        .awaitPendingRevocations()
                        .get(5, TimeUnit.SECONDS)
        );

        var error = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(
                "TOKEN_REVOCATION_UNCONFIRMED",
                error.getCode()
        );
    }

    @Test
    void conditionalLogoutReturnsNotRequiredForOldSession()
            throws Exception {

        var previous = openSession(
                "previous-token",
                "previous-session"
        );

        var current = openSession(
                "current-token",
                "current-session"
        );

        var result = authenticationService
                .logoutIfCurrentWithStatus(previous)
                .get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.NOT_REQUIRED,
                result
        );

        assertTrue(sessionManager.isCurrent(current));

        assertEquals(0, logoutRequests.get());
    }

    @Test
    void pendingRevocationIsTrackedUntilCompletion()
            throws Exception {

        releaseLogout = new CountDownLatch(1);

        openSession("demo-token", "demo-session");

        var logout = authenticationService.logoutWithStatus();

        assertTrue(
                logoutReceived.await(5, TimeUnit.SECONDS)
        );

        assertEquals(
                1,
                authenticationService.pendingRevocationCount()
        );

        var pending =
                authenticationService.awaitPendingRevocations();

        assertFalse(pending.isDone());

        assertTrue(sessionManager.current().isEmpty());

        releaseLogout.countDown();

        pending.get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.CONFIRMED,
                logout.get(5, TimeUnit.SECONDS)
        );

        assertEquals(
                0,
                authenticationService.pendingRevocationCount()
        );
    }

    @Test
    void cancellingLogoutFutureDoesNotCancelRevocation()
            throws Exception {

        releaseLogout = new CountDownLatch(1);

        openSession("demo-token", "demo-session");

        var logout = authenticationService.logoutWithStatus();

        assertTrue(
                logoutReceived.await(5, TimeUnit.SECONDS)
        );

        assertTrue(logout.cancel(false));

        assertEquals(
                1,
                authenticationService.pendingRevocationCount()
        );

        var pending =
                authenticationService.awaitPendingRevocations();

        releaseLogout.countDown();

        pending.get(5, TimeUnit.SECONDS);

        assertTrue(logout.isCancelled());

        assertEquals(1, logoutRequests.get());

        assertEquals(
                0,
                authenticationService.pendingRevocationCount()
        );
    }

    @Test
    void repeatedLogoutDoesNotSendDuplicateRequest()
            throws Exception {

        releaseLogout = new CountDownLatch(1);

        openSession("demo-token", "demo-session");

        var first = authenticationService.logoutWithStatus();

        assertTrue(
                logoutReceived.await(5, TimeUnit.SECONDS)
        );

        var second = authenticationService.logoutWithStatus()
                .get(5, TimeUnit.SECONDS);

        assertEquals(
                TokenRevocationStatus.NOT_REQUIRED,
                second
        );

        assertEquals(1, logoutRequests.get());

        releaseLogout.countDown();

        assertEquals(
                TokenRevocationStatus.CONFIRMED,
                first.get(5, TimeUnit.SECONDS)
        );
    }

    @Test
    void shutdownWaitsForPreviouslyStartedRevocation()
            throws Exception {

        releaseLogout = new CountDownLatch(1);

        openSession("demo-token", "demo-session");

        authenticationService.logoutWithStatus();

        assertTrue(
                logoutReceived.await(5, TimeUnit.SECONDS)
        );

        var lifecycle = new SessionLifecycleManager(
                authenticationService,
                () -> {}
        );

        var shutdownManager = new ApplicationShutdownManager(
                authenticationService,
                lifecycle,
                Duration.ofSeconds(3)
        );

        var shutdown = shutdownManager.shutdown();

        assertFalse(shutdown.isDone());

        releaseLogout.countDown();

        shutdown.get(5, TimeUnit.SECONDS);

        assertEquals(1, logoutRequests.get());

        assertEquals(
                0,
                authenticationService.pendingRevocationCount()
        );
    }

    @Test
    void shutdownReportsFailureOfPendingRevocation()
            throws Exception {

        releaseLogout = new CountDownLatch(1);

        logoutStatus = 500;

        openSession("demo-token", "demo-session");

        authenticationService.logoutWithStatus();

        assertTrue(
                logoutReceived.await(5, TimeUnit.SECONDS)
        );

        var lifecycle = new SessionLifecycleManager(
                authenticationService,
                () -> {}
        );

        var shutdownManager = new ApplicationShutdownManager(
                authenticationService,
                lifecycle,
                Duration.ofSeconds(3)
        );

        var shutdown = shutdownManager.shutdown();

        assertFalse(shutdown.isDone());

        releaseLogout.countDown();

        var exception = assertThrows(
                ExecutionException.class,
                () -> shutdown.get(5, TimeUnit.SECONDS)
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
    }

    @Test
    void shutdownTimeoutDoesNotRestoreLocalSession()
            throws Exception {

        releaseLogout = new CountDownLatch(1);

        openSession("demo-token", "demo-session");

        var lifecycle = new SessionLifecycleManager(
                authenticationService,
                () -> {}
        );

        var shutdownManager = new ApplicationShutdownManager(
                authenticationService,
                lifecycle,
                Duration.ofMillis(300)
        );

        var shutdown = shutdownManager.shutdown();

        try {

            var exception = assertThrows(
                    ExecutionException.class,
                    () -> shutdown.get(3, TimeUnit.SECONDS)
            );

            assertInstanceOf(
                    TimeoutException.class,
                    exception.getCause()
            );

            assertTrue(sessionManager.current().isEmpty());

            assertFalse(sessionManager.isAuthenticated());

        } finally {

            releaseLogout.countDown();
        }

        authenticationService.awaitPendingRevocations()
                .get(5, TimeUnit.SECONDS);
    }
    
    
    private void assertRejectedLogin(
            String expectedCode
    ) throws Exception {

        var future = login();

        awaitLoginRequest();

        releaseLogin.countDown();

        ExecutionException exception = assertThrows(
                ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS)
        );

        ApiException error = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(expectedCode, error.getCode());

        assertEquals(1, logoutRequests.get());

        assertEquals(
                "Bearer demo-token",
                revokedAuthorization.get()
        );

        assertTrue(sessionManager.current().isEmpty());

        assertFalse(sessionManager.isAuthenticated());

        assertFalse(authenticationService.isAuthenticating());
    }

    @Test
    void mismatchedTerminalRejectsLoginAndRevokesToken()
            throws Exception {

        loginResponseBody = loginJson().replace(
                "\"ATM-001\"",
                "\"ATM-002\""
        );

        assertRejectedLogin("INVALID_BANKING_DATA");
    }

    @Test
    void mismatchedCardRejectsLoginAndRevokesToken()
            throws Exception {

        loginResponseBody = loginJson().replace(
                "**** **** **** 0001",
                "**** **** **** 0002"
        );

        assertRejectedLogin("INVALID_BANKING_DATA");
    }

    @Test
    void invalidSessionStatusRejectsLoginAndRevokesToken()
            throws Exception {

        loginResponseBody = loginJson().replace(
                "\"status\": \"ACTIVE\"",
                "\"status\": \"TERMINATED\""
        );

        assertRejectedLogin("INVALID_BANKING_DATA");
    }

    @Test
    void unsupportedTokenTypeRejectsLoginAndRevokesToken()
            throws Exception {

        loginResponseBody = loginJson().replace(
                "\"Bearer\"",
                "\"Basic\""
        );

        assertRejectedLogin("INVALID_BANKING_DATA");
    }

    @Test
    void invalidAccountCurrencyRejectsLoginAndRevokesToken()
            throws Exception {

        loginResponseBody = loginJson().replace(
                "\"accounts\": []",
                """
                "accounts": [
                    {
                      "id": 1,
                      "masked_number": "****0001",
                      "account_type": "CURRENT",
                      "currency": "EUR",
                      "balance": "2500.00",
                      "formatted_balance": "2500 EUR",
                      "status": "ACTIVE",
                      "is_default": true
                    }
                ]
                """
        );

        assertRejectedLogin("INVALID_BANKING_DATA");
    }

    @Test
    void failedRevocationOfInvalidLoginIsReported()
            throws Exception {

        logoutStatus = 500;

        loginResponseBody = loginJson().replace(
                "\"ATM-001\"",
                "\"ATM-002\""
        );

        assertRejectedLogin(
                "TOKEN_REVOCATION_UNCONFIRMED"
        );
    }

}
