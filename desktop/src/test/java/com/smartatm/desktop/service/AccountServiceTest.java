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
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class AccountServiceTest {

    private HttpServer server;
    private ExecutorService executor;

    private SessionManager manager;
    private AccountService service;

    private AtomicLong clock;
    private AtomicInteger requests;

    private CountDownLatch requestReceived;
    private CountDownLatch releaseResponse;

    private volatile int responseStatus;
    private volatile String responseBody;

    @BeforeEach
    void setUp() throws Exception {

        clock = new AtomicLong();
        requests = new AtomicInteger();

        requestReceived = new CountDownLatch(1);
        releaseResponse = new CountDownLatch(1);

        responseStatus = 200;
        responseBody = success(accountJson());

        manager = new SessionManager(clock::get);

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        executor = Executors.newCachedThreadPool();

        server.setExecutor(executor);

        server.createContext(
                "/api/v1/accounts",
                this::handleRequest
        );

        server.start();

        ApiClient client = new ApiClient(
                "http://127.0.0.1:"
                + server.getAddress().getPort()
                + "/api/v1/"
        );

        service = new AccountService(client, manager);
    }

    @AfterEach
    void tearDown() {

        releaseResponse.countDown();

        server.stop(0);

        executor.shutdownNow();

        manager.clear();
    }

    private void handleRequest(
            HttpExchange exchange
    ) throws IOException {

        try {

            requests.incrementAndGet();

            requestReceived.countDown();

            if (!releaseResponse.await(
                    5, TimeUnit.SECONDS
            )) {

                exchange.sendResponseHeaders(500, -1);

                return;
            }

            byte[] body = responseBody.getBytes(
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

    private static String accountJson() {

        return """
                {
                  "id": 1,
                  "masked_number": "****0001",
                  "account_type": "CURRENT",
                  "currency": "USD",
                  "balance": "2500.00",
                  "formatted_balance": "$2,500.00",
                  "status": "ACTIVE",
                  "is_default": true
                }
                """;
    }

    private static String success(String accounts) {

        return """
                {
                  "success": true,
                  "code": "ACCOUNTS_RETRIEVED",
                  "message": "Accounts retrieved",
                  "data": [%s]
                }
                """.formatted(accounts);
    }

    private void reject(int status, String code) {

        responseStatus = status;

        responseBody = """
                {
                  "success": false,
                  "code": "%s",
                  "message": "Request rejected"
                }
                """.formatted(code);
    }

    private BankingSession openSession(String token) {

        OffsetDateTime now = OffsetDateTime.now();

        return manager.open(
                new LoginResponse(
                        token,
                        "Bearer",
                        new SessionDto(
                                token + "-session",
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

    private void advance(long seconds) {

        clock.addAndGet(
                TimeUnit.SECONDS.toNanos(seconds)
        );
    }

    private void awaitRequest() throws Exception {

        assertTrue(
                requestReceived.await(
                        5, TimeUnit.SECONDS
                )
        );
    }

    private void assertFailure(
            String code,
            CompletableFuture<?> future
    ) {

        ExecutionException exception = assertThrows(
                ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS)
        );

        ApiException error = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(code, error.getCode());
    }

    @Test
    void validAccountsAreReturned() throws Exception {

        openSession("demo-token");

        releaseResponse.countDown();

        var accounts = service.getAccounts()
                .get(5, TimeUnit.SECONDS);

        assertEquals(1, accounts.size());

        assertEquals("USD", accounts.getFirst().currency());

        assertEquals(
                new BigDecimal("2500.00"),
                accounts.getFirst().balance()
        );

        assertThrows(
                UnsupportedOperationException.class,
                accounts::clear
        );

        assertEquals(1, requests.get());
    }

    @Test
    void invalidCurrencyIsRejected() {

        openSession("demo-token");

        responseBody = success(
                accountJson().replace("USD", "EUR")
        );

        releaseResponse.countDown();

        assertFailure(
                "INVALID_BANKING_DATA",
                service.getAccounts()
        );
    }

    @Test
    void negativeBalanceIsRejected() {

        openSession("demo-token");

        responseBody = success(
                accountJson().replace(
                        "2500.00", "-2500.00"
                )
        );

        releaseResponse.countDown();

        assertFailure(
                "INVALID_BANKING_DATA",
                service.getAccounts()
        );
    }

    @Test
    void duplicateAccountsAreRejected() {

        openSession("demo-token");

        responseBody = success(
                accountJson() + "," + accountJson()
        );

        releaseResponse.countDown();

        assertFailure(
                "INVALID_BANKING_DATA",
                service.getAccounts()
        );
    }

    @Test
    void missingSessionDoesNotCallApi() {

        assertFailure(
                "UNAUTHENTICATED",
                service.getAccounts()
        );

        assertEquals(0, requests.get());
    }

    @Test
    void responseAfterAbsoluteExpirationIsRejected()
            throws Exception {

        openSession("demo-token");

        var future = service.getAccounts();

        awaitRequest();

        advance(600);

        releaseResponse.countDown();

        assertFailure("SESSION_EXPIRED", future);

        assertFalse(manager.isAuthenticated());
    }

    @Test
    void responseAfterIdleExpirationIsRejected()
            throws Exception {

        openSession("demo-token");

        var future = service.getAccounts();

        awaitRequest();

        advance(120);

        releaseResponse.countDown();

        assertFailure("SESSION_TIMEOUT", future);

        assertFalse(manager.isAuthenticated());
    }

    @Test
    void responseAfterLogoutIsRejected()
            throws Exception {

        openSession("demo-token");

        var future = service.getAccounts();

        awaitRequest();

        manager.detach();

        releaseResponse.countDown();

        assertFailure("SESSION_CHANGED", future);

        assertTrue(manager.current().isEmpty());
    }

    @Test
    void oldResponseCannotAffectNewSession()
            throws Exception {

        openSession("previous-token");

        var future = service.getAccounts();

        awaitRequest();

        manager.detach();

        BankingSession current =
                openSession("current-token");

        releaseResponse.countDown();

        assertFailure("SESSION_CHANGED", future);

        assertSame(current, manager.requireSession());
    }

    @Test
    void unauthorizedResponseClearsCurrentSession() {

        openSession("demo-token");

        reject(401, "UNAUTHENTICATED");

        releaseResponse.countDown();

        assertFailure(
                "UNAUTHENTICATED",
                service.getAccounts()
        );

        assertTrue(manager.current().isEmpty());
    }

    @Test
    void forbiddenResponseClearsCurrentSession() {

        openSession("demo-token");

        reject(403, "FORBIDDEN");

        releaseResponse.countDown();

        assertFailure(
                "FORBIDDEN",
                service.getAccounts()
        );

        assertTrue(manager.current().isEmpty());
    }

    @Test
    void lateUnauthorizedResponsePreservesNewSession()
            throws Exception {

        openSession("previous-token");

        reject(401, "UNAUTHENTICATED");

        var future = service.getAccounts();

        awaitRequest();

        manager.detach();

        BankingSession current =
                openSession("current-token");

        releaseResponse.countDown();

        assertFailure("UNAUTHENTICATED", future);

        assertSame(current, manager.requireSession());
    }
}
