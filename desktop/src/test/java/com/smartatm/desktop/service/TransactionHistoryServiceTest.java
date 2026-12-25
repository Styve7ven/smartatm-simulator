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
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class TransactionHistoryServiceTest {

    private HttpServer server;
    private ExecutorService executor;
    private SessionManager manager;
    private TransactionHistoryService service;
    private AtomicLong clock;
    private AtomicInteger requests;
    private CountDownLatch requestReceived;
    private CountDownLatch releaseResponse;

    private volatile int responseStatus;
    private volatile String responseBody;
    private volatile String requestMethod;
    private volatile String requestPath;
    private volatile String authorization;

    @BeforeEach
    void setUp() throws Exception {

        clock = new AtomicLong();
        requests = new AtomicInteger();
        manager = new SessionManager(clock::get);

        requestReceived = new CountDownLatch(1);
        releaseResponse = new CountDownLatch(1);

        responseStatus = 200;
        responseBody = success(usdTransaction());

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.createContext("/api/v1/transactions", this::handleRequest);
        server.start();

        ApiClient client = new ApiClient(
                "http://127.0.0.1:"
                + server.getAddress().getPort()
                + "/api/v1/"
        );

        service = new TransactionHistoryService(client, manager);
    }

    @AfterEach
    void tearDown() {
        releaseResponse.countDown();
        if (server != null) {
            server.stop(0);
        }
        executor.shutdownNow();
        manager.clear();
    }

    private void handleRequest(HttpExchange exchange) throws IOException {

        try {
            requests.incrementAndGet();
            requestMethod = exchange.getRequestMethod();
            requestPath = exchange.getRequestURI().toString();
            authorization = exchange.getRequestHeaders().getFirst("Authorization");

            requestReceived.countDown();

            if (!releaseResponse.await(5, TimeUnit.SECONDS)) {
                exchange.sendResponseHeaders(500, -1);
                return;
            }

            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders().set(
                    "Content-Type",
                    "application/json"
            );
            exchange.sendResponseHeaders(responseStatus, body.length);
            exchange.getResponseBody().write(body);

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            exchange.close();
        }
    }

    private static String usdTransaction() {
        return """
                {
                  "reference": "TXN-USD-001",
                  "type": "WITHDRAWAL",
                  "status": "COMPLETED",
                  "account_id": 1,
                  "masked_account_number": "****0001",
                  "currency": "USD",
                  "amount": "100.00",
                  "fee": "0.00",
                  "balance_before": "2500.00",
                  "balance_after": "2400.00",
                  "terminal_code": "ATM-002",
                  "created_at": "2026-12-25T10:00:00+02:00"
                }
                """;
    }

    private static String cdfTransaction() {
        return """
                {
                  "reference": "TXN-CDF-001",
                  "type": "WITHDRAWAL",
                  "status": "COMPLETED",
                  "account_id": 2,
                  "masked_account_number": "****0002",
                  "currency": "CDF",
                  "amount": "50000.00",
                  "fee": "0.00",
                  "balance_before": "5000000.00",
                  "balance_after": "4950000.00",
                  "terminal_code": "ATM-001",
                  "created_at": "2026-12-25T09:00:00+02:00"
                }
                """;
    }

    private static String success(String transactions) {
        return """
                {
                  "success": true,
                  "code": "TRANSACTIONS_RETRIEVED",
                  "message": "Transaction history retrieved",
                  "data": [%s]
                }
                """.formatted(transactions);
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

        return manager.open(new LoginResponse(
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
                List.of(
                        new AccountDto(
                                1L, "****0001", "CURRENT", "USD",
                                new BigDecimal("2200.00"), "$2,200.00",
                                "ACTIVE", true
                        ),
                        new AccountDto(
                                2L, "****0002", "CURRENT", "CDF",
                                new BigDecimal("4900000.00"), "4,900,000 FC",
                                "ACTIVE", false
                        )
                )
        ));
    }

    private void awaitRequest() throws Exception {
        assertTrue(requestReceived.await(5, TimeUnit.SECONDS));
    }

    private void advance(long seconds) {
        clock.addAndGet(TimeUnit.SECONDS.toNanos(seconds));
    }

    private void assertFailure(String code, CompletableFuture<?> future) {

        ExecutionException exception = assertThrows(
                ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS)
        );

        ApiException apiError = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(code, apiError.getCode());
    }

    @Test
    void validHistoryReturnsUsdAndCdfInServerOrder() throws Exception {

        BankingSession expected = openSession("demo-token");
        responseBody = success(usdTransaction() + "," + cdfTransaction());
        releaseResponse.countDown();

        var transactions = service.getTransactions().get(5, TimeUnit.SECONDS);

        assertEquals(2, transactions.size());
        assertEquals("TXN-USD-001", transactions.getFirst().reference());
        assertEquals("USD", transactions.getFirst().currency());
        assertEquals("ATM-002", transactions.getFirst().terminalCode());
        assertEquals(new BigDecimal("100.00"), transactions.getFirst().amount());
        assertEquals("CDF", transactions.getLast().currency());
        assertEquals(new BigDecimal("50000.00"), transactions.getLast().amount());

        assertThrows(UnsupportedOperationException.class, transactions::clear);
        assertSame(expected, manager.requireSession());
        assertEquals(1, requests.get());
        assertEquals("GET", requestMethod);
        assertEquals("/api/v1/transactions", requestPath);
        assertEquals("Bearer demo-token", authorization);
    }

    private static String usdDeposit() {
        return usdTransaction()
                .replace("TXN-USD-001", "TXN-USD-DEP-001")
                .replace("WITHDRAWAL", "DEPOSIT")
                .replace("2400.00", "2600.00");
    }

    private static String cdfDeposit() {
        return cdfTransaction()
                .replace("TXN-CDF-001", "TXN-CDF-DEP-001")
                .replace("WITHDRAWAL", "DEPOSIT")
                .replace("4950000.00", "5050000.00");
    }

    @Test
    void mixedHistoryReturnsDepositsAndWithdrawalsInServerOrder() throws Exception {
        BankingSession current = openSession("demo-token");
        responseBody = success(usdDeposit() + "," + cdfTransaction());
        releaseResponse.countDown();

        var transactions = service.getTransactions().get(5, TimeUnit.SECONDS);

        assertEquals(2, transactions.size());
        assertTrue(transactions.getFirst().isDeposit());
        assertEquals("USD", transactions.getFirst().currency());
        assertTrue(transactions.getLast().isWithdrawal());
        assertEquals("CDF", transactions.getLast().currency());
        assertSame(current, manager.requireSession());
    }

    @Test
    void cdfDepositIsAccepted() throws Exception {
        openSession("demo-token");
        responseBody = success(cdfDeposit());
        releaseResponse.countDown();

        var transaction = service.getTransactions().get(5, TimeUnit.SECONDS).getFirst();

        assertTrue(transaction.isDeposit());
        assertEquals("CDF", transaction.currency());
        assertEquals(new BigDecimal("5050000.00"), transaction.balanceAfter());
    }

    @Test
    void depositWithFeeUsesNetCredit() throws Exception {
        openSession("demo-token");
        responseBody = success(usdDeposit()
                .replace("\"fee\": \"0.00\"", "\"fee\": \"2.00\"")
                .replace("2600.00", "2598.00"));
        releaseResponse.countDown();

        var transaction = service.getTransactions().get(5, TimeUnit.SECONDS).getFirst();

        assertTrue(transaction.isDeposit());
        assertEquals(new BigDecimal("2.00"), transaction.fee());
        assertEquals(new BigDecimal("2598.00"), transaction.balanceAfter());
    }

    @Test
    void invalidDepositAmountsAndBalancesAreRejected() {
        BankingSession current = openSession("demo-token");
        releaseResponse.countDown();

        for (String invalid : List.of(
                usdDeposit().replace("2600.00", "2400.00"),
                usdDeposit().replace("2600.00", "2601.00"),
                usdDeposit().replace("COMPLETED", "PENDING"),
                usdDeposit().replace("\"amount\": \"100.00\"", "\"amount\": \"0.00\""),
                usdDeposit().replace("\"amount\": \"100.00\"", "\"amount\": \"100.001\""),
                usdDeposit().replace("\"fee\": \"0.00\"", "\"fee\": \"-1.00\""),
                usdDeposit()
                        .replace("\"fee\": \"0.00\"", "\"fee\": \"100.00\"")
                        .replace("2600.00", "2500.00"),
                usdDeposit()
                        .replace("\"fee\": \"0.00\"", "\"fee\": \"101.00\"")
                        .replace("2600.00", "2499.00")
        )) {
            responseBody = success(invalid);
            assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());
            assertSame(current, manager.requireSession());
        }
    }

    @Test
    void depositFromForeignAccountIsRejected() {
        BankingSession current = openSession("demo-token");
        releaseResponse.countDown();

        for (String invalid : List.of(
                usdDeposit().replace("\"account_id\": 1", "\"account_id\": 999"),
                usdDeposit().replace("****0001", "****9999"),
                usdDeposit().replace("\"USD\"", "\"CDF\"")
        )) {
            responseBody = success(invalid);
            assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());
            assertSame(current, manager.requireSession());
        }
    }

    @Test
    void duplicateReferenceAcrossTransactionTypesIsRejected() {
        openSession("demo-token");
        responseBody = success(usdDeposit().replace("TXN-USD-DEP-001", "TXN-USD-001")
                + "," + usdTransaction());
        releaseResponse.countDown();

        assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());
    }

    @Test
    void emptyHistoryIsAccepted() throws Exception {
        openSession("demo-token");
        responseBody = success("");
        releaseResponse.countDown();

        assertTrue(service.getTransactions().get(5, TimeUnit.SECONDS).isEmpty());
    }

    @Test
    void missingSessionDoesNotCallApi() {
        assertFailure("UNAUTHENTICATED", service.getTransactions());
        assertEquals(0, requests.get());
    }

    @Test
    void invalidEnvelopeCodeIsRejected() {
        openSession("demo-token");
        responseBody = success(usdTransaction()).replace(
                "TRANSACTIONS_RETRIEVED", "WITHDRAWAL_SUCCESS"
        );
        releaseResponse.countDown();

        assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());
        assertTrue(manager.isAuthenticated());
    }

    @Test
    void foreignAccountAndInconsistentAccountIdentityAreRejected() {

        BankingSession expected = openSession("demo-token");
        releaseResponse.countDown();

        for (String invalid : List.of(
                usdTransaction().replace("\"account_id\": 1", "\"account_id\": 999"),
                usdTransaction().replace("****0001", "****9999"),
                usdTransaction().replace("\"USD\"", "\"CDF\"")
        )) {
            responseBody = success(invalid);
            assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());
            assertSame(expected, manager.requireSession());
        }
    }

    @Test
    void malformedTransactionsAndInvalidFinancialDataAreRejected() {

        openSession("demo-token");
        releaseResponse.countDown();

        for (String invalid : List.of(
                "null",
                usdTransaction().replace("TXN-USD-001", ""),
                usdTransaction().replace("WITHDRAWAL", "UNKNOWN"),
                usdTransaction().replace("COMPLETED", "PENDING"),
                usdTransaction().replace("\"100.00\"", "\"0.00\""),
                usdTransaction().replace("\"100.00\"", "\"-100.00\""),
                usdTransaction().replace("\"100.00\"", "\"100.001\""),
                usdTransaction().replace("\"fee\": \"0.00\"", "\"fee\": \"-1.00\""),
                usdTransaction().replace("\"2400.00\"", "\"-2400.00\""),
                usdTransaction().replace("\"2400.00\"", "\"2399.00\""),
                usdTransaction().replace("\"ATM-002\"", "\"\""),
                usdTransaction().replace("\"2026-12-25T10:00:00+02:00\"", "null")
        )) {
            responseBody = success(invalid);
            assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());
            assertTrue(manager.isAuthenticated());
        }
    }

    @Test
    void duplicateReferencesAreRejected() {
        openSession("demo-token");
        responseBody = success(usdTransaction() + "," + usdTransaction());
        releaseResponse.countDown();

        assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());
    }

    @Test
    void oversizedHistoryIsRejected() {
        openSession("demo-token");

        responseBody = success(
                IntStream.range(0, 21)
                        .mapToObj(i -> usdTransaction().replace("TXN-USD-001", "TXN-" + i))
                        .collect(Collectors.joining(","))
        );

        releaseResponse.countDown();
        assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());
    }

    @Test
    void unsortedHistoryIsRejectedButEqualTimestampsAreAccepted() throws Exception {

        openSession("demo-token");
        releaseResponse.countDown();

        responseBody = success(cdfTransaction() + "," + usdTransaction());
        assertFailure("INVALID_TRANSACTION_RESPONSE", service.getTransactions());

        responseBody = success(
                usdTransaction() + "," + cdfTransaction().replace(
                        "T09:00:00", "T10:00:00"
                )
        );
        assertEquals(2, service.getTransactions().get(5, TimeUnit.SECONDS).size());
    }

    @Test
    void responseAfterLogoutIsRejected() throws Exception {

        openSession("demo-token");
        var future = service.getTransactions();
        awaitRequest();

        manager.detach();
        releaseResponse.countDown();

        assertFailure("SESSION_CHANGED", future);
        assertTrue(manager.current().isEmpty());
    }

    @Test
    void oldSuccessCannotExposeHistoryToNewSession() throws Exception {

        openSession("previous-token");
        var future = service.getTransactions();
        awaitRequest();

        manager.detach();
        BankingSession current = openSession("current-token");
        releaseResponse.countDown();

        assertFailure("SESSION_CHANGED", future);
        assertSame(current, manager.requireSession());
    }

    @Test
    void responseAfterAbsoluteExpirationIsRejected() throws Exception {

        openSession("demo-token");
        var future = service.getTransactions();
        awaitRequest();

        advance(600);
        releaseResponse.countDown();

        assertFailure("SESSION_EXPIRED", future);
        assertFalse(manager.isAuthenticated());
    }

    @Test
    void responseAfterInactivityExpirationIsRejected() throws Exception {

        openSession("demo-token");
        var future = service.getTransactions();
        awaitRequest();

        advance(120);
        releaseResponse.countDown();

        assertFailure("SESSION_TIMEOUT", future);
        assertFalse(manager.isAuthenticated());
    }

    @Test
    void authenticationAndTerminalRejectionsClearCurrentSession() {

        releaseResponse.countDown();

        openSession("token-401");
        reject(401, "UNAUTHENTICATED");
        assertFailure("UNAUTHENTICATED", service.getTransactions());
        assertTrue(manager.current().isEmpty());

        openSession("token-403");
        reject(403, "FORBIDDEN");
        assertFailure("FORBIDDEN", service.getTransactions());
        assertTrue(manager.current().isEmpty());

        openSession("token-503");
        reject(503, "ATM_UNAVAILABLE");
        assertFailure("ATM_UNAVAILABLE", service.getTransactions());
        assertTrue(manager.current().isEmpty());
    }

    @Test
    void lateUnauthorizedResponsePreservesNewSession() throws Exception {

        openSession("previous-token");
        reject(401, "UNAUTHENTICATED");

        var future = service.getTransactions();
        awaitRequest();

        manager.detach();
        BankingSession current = openSession("current-token");
        releaseResponse.countDown();

        assertFailure("UNAUTHENTICATED", future);
        assertSame(current, manager.requireSession());
    }

    @Test
    void networkFailurePreservesCurrentSession() {

        BankingSession current = openSession("demo-token");
        server.stop(0);
        server = null;

        assertFailure("NETWORK_ERROR", service.getTransactions());
        assertSame(current, manager.requireSession());
    }

    @Test
    void cancelingPublicFutureDoesNotCancelSessionInvalidation() throws Exception {

        openSession("demo-token");
        reject(401, "UNAUTHENTICATED");

        var future = service.getTransactions();
        awaitRequest();

        assertTrue(future.cancel(true));
        releaseResponse.countDown();

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);

        while (manager.current().isPresent() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }

        assertTrue(future.isCancelled());
        assertTrue(manager.current().isEmpty());
    }
}
