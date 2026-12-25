/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartatm.desktop.dto.*;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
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
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class DepositServiceTest {

    private static final String DEPOSIT_PATH = "/api/v1/transactions/deposit";
    private static final String RECONCILE_PATH = DEPOSIT_PATH + "/reconcile";
    private static final String CARD = "**** **** **** 0001";

    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicLong clock = new AtomicLong();
    private final BlockingQueue<CapturedRequest> captured = new LinkedBlockingQueue<>();

    private HttpServer server;
    private ExecutorService executor;
    private SessionManager manager;
    private DepositService service;

    private volatile ResponsePlan plan;

    private record ResponsePlan(int status, String body, CountDownLatch gate) {
    }

    private record CapturedRequest(
            String path, String method, String authorization, JsonNode body
    ) {
    }

    @BeforeEach
    void setUp() throws Exception {
        requests.set(0);
        clock.set(0);
        captured.clear();

        reply(201, success(usdTransaction()));
        manager = new SessionManager(clock::get);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        // HttpServer matches the path prefix; both endpoints are captured.
        server.createContext(DEPOSIT_PATH, this::handleRequest);
        server.start();

        ApiClient client = new ApiClient(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1/"
        );
        service = new DepositService(client, manager);
        openSession("original-token");
    }

    @AfterEach
    void tearDown() {
        if (plan != null) {
            plan.gate().countDown();
        }
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
        if (manager != null) {
            manager.clear();
        }
    }

    private void handleRequest(HttpExchange exchange) throws IOException {
        try {
            // Snapshot the response before notifying the test.
            ResponsePlan response = plan;
            JsonNode body = mapper.readTree(exchange.getRequestBody().readAllBytes());
            requests.incrementAndGet();
            captured.add(new CapturedRequest(
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestMethod(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    body
            ));

            if (!response.gate().await(8, TimeUnit.SECONDS)) {
                exchange.sendResponseHeaders(500, -1);
                return;
            }

            byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), bytes.length);
            exchange.getResponseBody().write(bytes);

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            exchange.close();
        }
    }

    private void reply(int status, String body) {
        plan = new ResponsePlan(status, body, new CountDownLatch(0));
    }

    private CountDownLatch holdReply(int status, String body) {
        CountDownLatch gate = new CountDownLatch(1);
        plan = new ResponsePlan(status, body, gate);
        return gate;
    }

    private CapturedRequest takeRequest() throws InterruptedException {
        CapturedRequest request = captured.poll(5, TimeUnit.SECONDS);
        assertNotNull(request, "No HTTP request was received");
        return request;
    }

    private static BigDecimal amount(String value) {
        return new BigDecimal(value);
    }

    private static List<AccountDto> accounts() {
        return List.of(
                new AccountDto(1, "****0001", "CURRENT", "USD",
                        amount("2500.00"), "2500.00 USD", "ACTIVE", true),
                new AccountDto(2, "****0002", "CURRENT", "CDF",
                        amount("5000000.00"), "5000000.00 CDF", "ACTIVE", false)
        );
    }

    private void openSession(String token) {
        openSession(token, CARD, "ATM-001", "CUS-000001", accounts());
    }

    private void openSession(
            String token, String card, String terminal, String customer,
            List<AccountDto> accounts
    ) {
        OffsetDateTime now = OffsetDateTime.now();
        manager.open(new LoginResponse(
                token, "Bearer",
                new SessionDto(token + "-session", "ACTIVE",
                        now, now.plusMinutes(10), 600, 120, 120),
                new CustomerDto(customer, "Demo", "Customer", "Demo Customer"),
                new CardDto(card, "DEMO CUSTOMER", "12/29", "ACTIVE"),
                new AtmDto(terminal, "Smart Bank", "Goma",
                        "ACTIVE", true, List.of("USD", "CDF")),
                accounts
        ));
    }

    private static String usdTransaction() {
        return """
                {
                  "reference": "TXN-DEPOSIT-001",
                  "type": "DEPOSIT",
                  "status": "COMPLETED",
                  "account_id": 1,
                  "masked_account_number": "****0001",
                  "currency": "USD",
                  "amount": "100.00",
                  "fee": "0.00",
                  "balance_before": "2500.00",
                  "balance_after": "2600.00",
                  "terminal_code": "ATM-001",
                  "created_at": "2026-12-25T10:00:00+00:00"
                }
                """;
    }

    private static String cdfTransaction() {
        return usdTransaction()
                .replace("\"account_id\": 1", "\"account_id\": 2")
                .replace("****0001", "****0002")
                .replace("\"USD\"", "\"CDF\"")
                .replace("\"100.00\"", "\"50000.00\"")
                .replace("\"2500.00\"", "\"5000000.00\"")
                .replace("\"2600.00\"", "\"5050000.00\"");
    }

    private static String success(String transaction) {
        return """
                {
                  "success": true,
                  "code": "DEPOSIT_SUCCESS",
                  "message": "Deposit completed.",
                  "data": %s
                }
                """.formatted(transaction);
    }

    private static String reconciled(String status, String transaction) {
        return """
                {
                  "success": true,
                  "code": "DEPOSIT_RECONCILED",
                  "message": "Deposit reconciliation completed.",
                  "data": {
                    "status": "%s",
                    "transaction": %s
                  }
                }
                """.formatted(status, transaction == null ? "null" : transaction);
    }

    private void reject(int status, String code) {
        reply(status, """
                {
                  "success": false,
                  "code": "%s",
                  "message": "Request rejected."
                }
                """.formatted(code));
    }

    private CompletableFuture<TransactionDto> depositUsd() {
        return service.deposit(1, amount("100.00"));
    }

    private static <T> T await(CompletableFuture<T> future) {
        return future.orTimeout(15, TimeUnit.SECONDS).join();
    }

    private static ApiException assertFailure(String code, CompletableFuture<?> future) {
        CompletionException exception = assertThrows(
                CompletionException.class, () -> await(future)
        );
        ApiException error = assertInstanceOf(ApiException.class, exception.getCause());
        assertEquals(code, error.getCode());
        return error;
    }

    private CapturedRequest makeUncertain() throws InterruptedException {
        reject(503, "INTERNAL_ERROR");
        assertFailure("INTERNAL_ERROR", depositUsd());
        CapturedRequest original = takeRequest();
        assertTrue(service.hasPendingDeposit());
        assertFalse(service.isProcessing());
        return original;
    }

    private void awaitIdle() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (service.isProcessing() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertFalse(service.isProcessing(), "Internal operation did not finish");
    }

    @Test
    void usdDepositIsCompletedAndRequestContainsOnlyRequiredFields() throws Exception {
        TransactionDto transaction = await(depositUsd());
        CapturedRequest request = takeRequest();

        assertTrue(transaction.isCompleted());
        assertEquals("DEPOSIT", transaction.type());
        assertEquals("USD", transaction.currency());
        assertEquals(amount("2600.00"), transaction.balanceAfter());
        assertEquals(DEPOSIT_PATH, request.path());
        assertEquals("POST", request.method());
        assertEquals("Bearer original-token", request.authorization());
        assertEquals(3, request.body().size());
        assertEquals(1, request.body().get("account_id").asInt());
        assertTrue(request.body().get("amount").isTextual());
        assertEquals("100.00", request.body().get("amount").asText());
        String key = request.body().get("idempotency_key").asText();
        assertEquals(key, UUID.fromString(key).toString());
        assertFalse(service.hasPendingDeposit());
        assertFalse(service.isProcessing());
        assertEquals(1, requests.get());
    }

    @Test
    void cdfDepositIsCompleted() throws Exception {
        reply(201, success(cdfTransaction()));
        TransactionDto transaction = await(service.deposit(2, amount("50000")));
        CapturedRequest request = takeRequest();

        assertEquals("CDF", transaction.currency());
        assertEquals(amount("5050000.00"), transaction.balanceAfter());
        assertEquals(2, request.body().get("account_id").asInt());
        assertEquals("50000.00", request.body().get("amount").asText());
        assertFalse(service.hasPendingDeposit());
    }

    @Test
    void validNonzeroFeeIsSubtractedFromCredit() {
        String transaction = usdTransaction()
                .replace("\"fee\": \"0.00\"", "\"fee\": \"2.00\"")
                .replace("\"2600.00\"", "\"2598.00\"");
        reply(201, success(transaction));

        assertEquals(amount("2598.00"), await(depositUsd()).balanceAfter());
        assertFalse(service.hasPendingDeposit());
    }

    @Test
    void depositRequiresAuthentication() {
        manager.clear();
        assertFailure("UNAUTHENTICATED", depositUsd());
        assertEquals(0, requests.get());
        assertFalse(service.hasPendingDeposit());
    }

    @Test
    void invalidAmountsAreRejectedLocally() {
        assertFailure("INVALID_DEPOSIT_AMOUNT", service.deposit(1, amount("15")));
        assertFailure("INVALID_DEPOSIT_AMOUNT", service.deposit(2, amount("7500")));
        assertFailure("INVALID_DEPOSIT_AMOUNT", service.deposit(1, null));
        assertEquals(0, requests.get());
        assertFalse(service.hasPendingDeposit());
    }

    @Test
    void unknownAccountIsRejectedLocally() {
        assertFailure("ACCOUNT_NOT_FOUND", service.deposit(999, amount("100")));
        assertEquals(0, requests.get());
        assertFalse(service.hasPendingDeposit());
    }

    @Test
    void concurrentDepositAndRecoveryAreBlocked() throws Exception {
        CountDownLatch release = holdReply(201, success(usdTransaction()));
        CompletableFuture<TransactionDto> first = depositUsd();
        try {
            takeRequest();
            assertTrue(service.isProcessing());
            assertFailure("DEPOSIT_IN_PROGRESS", depositUsd());
            assertFailure("DEPOSIT_IN_PROGRESS", service.retryPending());
            assertFailure("DEPOSIT_IN_PROGRESS", service.reconcilePending());
            assertEquals(1, requests.get());
        } finally {
            release.countDown();
        }
        await(first);
        assertFalse(service.hasPendingDeposit());
    }

    @Test
    void independentDepositsUseDifferentKeys() throws Exception {
        await(depositUsd());
        CapturedRequest first = takeRequest();

        await(depositUsd());
        CapturedRequest second = takeRequest();

        assertNotEquals(first.body().get("idempotency_key"),
                second.body().get("idempotency_key"));
        assertEquals(2, requests.get());
    }

    @Test
    void definitiveRejectionClearsFirstAttempt() {
        reject(422, "INVALID_DEPOSIT_AMOUNT");
        assertFailure("INVALID_DEPOSIT_AMOUNT", depositUsd());
        assertFalse(service.hasPendingDeposit());
        assertFalse(service.isProcessing());
    }

    @Test
    void businessCodeWithUnexpectedHttpStatusDoesNotClearPending() {
        reject(500, "INVALID_DEPOSIT_AMOUNT");
        assertFailure("INVALID_DEPOSIT_AMOUNT", depositUsd());
        assertTrue(service.hasPendingDeposit());
    }

    @Test
    void networkFailurePreservesPendingOperation() {
        server.stop(0);
        server = null;
        ApiException error = assertFailure("NETWORK_ERROR", depositUsd());

        assertTrue(error.isNetworkError());
        assertTrue(service.hasPendingDeposit());
        assertFalse(service.isProcessing());
    }

    @Test
    void uncertainDepositBlocksNewDepositAndRetryUsesSameRequest() throws Exception {
        CapturedRequest original = makeUncertain();

        assertFailure("DEPOSIT_PENDING", depositUsd());
        assertEquals(1, requests.get());

        reply(200, success(usdTransaction()));
        await(service.retryPending());
        CapturedRequest retry = takeRequest();

        assertEquals(DEPOSIT_PATH, retry.path());
        assertEquals(original.body(), retry.body());
        assertEquals(original.authorization(), retry.authorization());
        assertFalse(service.hasPendingDeposit());
        assertEquals(2, requests.get());
    }

    @Test
    void laterDefinitiveRejectionDoesNotErasePreviousUncertainty() throws Exception {
        makeUncertain();
        reject(422, "INVALID_DEPOSIT_AMOUNT");
        assertFailure("INVALID_DEPOSIT_AMOUNT", service.retryPending());
        assertTrue(service.hasPendingDeposit());
        assertFalse(service.isProcessing());
    }

    @Test
    void invalidCreditCalculationPreservesPending() {
        reply(201, success(usdTransaction().replace("2600.00", "2400.00")));
        assertFailure("INVALID_TRANSACTION_RESPONSE", depositUsd());
        assertTrue(service.hasPendingDeposit());
    }

    @Test
    void invalidFeeAndMoneyPrecisionPreservePending() {
        reply(201, success(usdTransaction().replace(
                "\"fee\": \"0.00\"", "\"fee\": \"-1.00\"")));
        assertFailure("INVALID_TRANSACTION_RESPONSE", depositUsd());
        assertTrue(service.hasPendingDeposit());

        reply(200, success(usdTransaction().replace(
                "\"2600.00\"", "\"2600.001\"")));
        assertFailure("INVALID_TRANSACTION_RESPONSE", service.retryPending());
        assertTrue(service.hasPendingDeposit());
    }

    @Test
    void withdrawalResponseCannotBeAcceptedAsDeposit() {
        reply(201, success(usdTransaction().replace(
                "\"type\": \"DEPOSIT\"", "\"type\": \"WITHDRAWAL\"")));
        assertFailure("INVALID_TRANSACTION_RESPONSE", depositUsd());
        assertTrue(service.hasPendingDeposit());
    }

    @Test
    void responseIdentityMustMatchOriginalRequest() {
        List<String> invalid = List.of(
                usdTransaction().replace("\"account_id\": 1", "\"account_id\": 2"),
                usdTransaction().replace("\"USD\"", "\"CDF\""),
                usdTransaction().replace("****0001", "****9999"),
                usdTransaction().replace("ATM-001", "ATM-002"),
                usdTransaction().replace("\"100.00\"", "\"200.00\"")
        );

        for (int i = 0; i < invalid.size(); i++) {
            reply(200, success(invalid.get(i)));
            assertFailure("INVALID_TRANSACTION_RESPONSE",
                    i == 0 ? depositUsd() : service.retryPending());
            assertTrue(service.hasPendingDeposit());
        }
    }

    @Test
    void malformedSuccessResponsePreservesPending() {
        reply(201, "{broken json");
        assertFailure("INVALID_RESPONSE", depositUsd());
        assertTrue(service.hasPendingDeposit());
    }

    @Test
    void lateDepositResponseDoesNotAffectNewSession() throws Exception {
        CountDownLatch release = holdReply(201, success(usdTransaction()));
        CompletableFuture<TransactionDto> future = depositUsd();
        try {
            takeRequest();
            manager.clear();
            openSession("new-token");
        } finally {
            release.countDown();
        }
        assertFailure("SESSION_CHANGED", future);
        assertTrue(service.hasPendingDeposit());
        assertEquals("new-token", manager.requireSession().token());
    }

    @Test
    void sessionExpirationWhileDepositIsInFlightPreservesPending() throws Exception {
        CountDownLatch release = holdReply(201, success(usdTransaction()));
        CompletableFuture<TransactionDto> future = depositUsd();
        try {
            takeRequest();
            clock.set(TimeUnit.SECONDS.toNanos(121));
        } finally {
            release.countDown();
        }
        assertFailure("SESSION_TIMEOUT", future);
        assertTrue(service.hasPendingDeposit());
    }

    @Test
    void cancelingPublicDepositFutureDoesNotCancelInternalBookkeeping() throws Exception {
        CountDownLatch release = holdReply(201, success(usdTransaction()));
        CompletableFuture<TransactionDto> future = depositUsd();
        try {
            takeRequest();
            assertTrue(future.cancel(true));
            assertTrue(future.isCancelled());
            assertTrue(service.isProcessing());
            assertFailure("DEPOSIT_IN_PROGRESS", depositUsd());
        } finally {
            release.countDown();
        }
        // Wait for the internal completion, not for the canceled public future.
        awaitIdle();
        assertFalse(service.hasPendingDeposit());
        assertEquals(1, requests.get());
    }

    @Test
    void verificationInOriginalSessionIsReadOnlyAndUnresolvedIsPreserved() throws Exception {
        CapturedRequest original = makeUncertain();
        reply(200, reconciled("UNRESOLVED", null));

        DepositReconciliationResult result = await(service.reconcilePending());
        CapturedRequest verification = takeRequest();

        assertTrue(result.isUnresolved());
        assertEquals(RECONCILE_PATH, verification.path());
        assertEquals("original-token-session",
                verification.body().get("original_session_uuid").asText());
        assertEquals(original.body().get("idempotency_key"),
                verification.body().get("idempotency_key"));
        assertEquals(original.body().get("amount"), verification.body().get("amount"));
        assertEquals(original.body().get("account_id"), verification.body().get("account_id"));
        assertTrue(service.hasPendingDeposit());
        assertEquals(2, requests.get());
    }

    @Test
    void retryAfterReauthenticationRequiresReconciliation() throws Exception {
        makeUncertain();
        manager.clear();
        openSession("new-token");

        assertTrue(service.canReconcilePending());
        assertFailure("DEPOSIT_RECONCILIATION_REQUIRED", service.retryPending());
        assertEquals(1, requests.get());
        assertTrue(service.hasPendingDeposit());
    }

    @Test
    void completedDepositCanBeReconciledAfterNewLogin() throws Exception {
        CapturedRequest original = makeUncertain();
        manager.clear();
        openSession("new-token");

        reply(200, reconciled("COMPLETED", usdTransaction()));
        DepositReconciliationResult result = await(service.reconcilePending());
        CapturedRequest verification = takeRequest();

        assertTrue(result.isCompleted());
        assertEquals("TXN-DEPOSIT-001", result.transaction().reference());
        assertEquals(RECONCILE_PATH, verification.path());
        assertEquals("Bearer new-token", verification.authorization());
        assertEquals("original-token-session",
                verification.body().get("original_session_uuid").asText());
        assertEquals(original.body().get("idempotency_key"),
                verification.body().get("idempotency_key"));
        assertFalse(service.hasPendingDeposit());
        assertEquals(2, requests.get());
    }

    @Test
    void notExecutedReconciliationAllowsNewDepositWithNewKey() throws Exception {
        CapturedRequest original = makeUncertain();
        manager.clear();
        openSession("new-token");

        reply(200, reconciled("NOT_EXECUTED", null));
        DepositReconciliationResult result = await(service.reconcilePending());
        assertTrue(result.isNotExecuted());
        assertNull(result.transaction());
        assertFalse(service.hasPendingDeposit());
        assertEquals(RECONCILE_PATH, takeRequest().path());

        reply(201, success(usdTransaction()));
        await(depositUsd());
        CapturedRequest next = takeRequest();
        assertEquals(DEPOSIT_PATH, next.path());
        assertNotEquals(original.body().get("idempotency_key"),
                next.body().get("idempotency_key"));
    }

    @Test
    void foreignCardCustomerTerminalAndMissingAccountCannotReconcile() throws Exception {
        makeUncertain();

        openSession("other-card", "**** **** **** 0002", "ATM-001",
                "CUS-000001", accounts());
        assertFalse(service.canReconcilePending());
        assertFailure("DEPOSIT_RECONCILIATION_UNAVAILABLE", service.reconcilePending());

        openSession("other-customer", CARD, "ATM-001", "CUS-000002", accounts());
        assertFalse(service.canReconcilePending());
        assertFailure("DEPOSIT_RECONCILIATION_UNAVAILABLE", service.reconcilePending());

        openSession("other-terminal", CARD, "ATM-002", "CUS-000001", accounts());
        assertFalse(service.canReconcilePending());
        assertFailure("DEPOSIT_RECONCILIATION_UNAVAILABLE", service.reconcilePending());

        openSession("missing-account", CARD, "ATM-001", "CUS-000001",
                List.of(accounts().get(1)));
        assertFalse(service.canReconcilePending());
        assertFailure("DEPOSIT_RECONCILIATION_UNAVAILABLE", service.reconcilePending());

        assertTrue(service.hasPendingDeposit());
        assertEquals(1, requests.get());
    }

    @Test
    void invalidReconciliationResultCannotClearPending() throws Exception {
        makeUncertain();

        for (String invalid : List.of(
                reconciled("UNKNOWN", null),
                reconciled("COMPLETED", null),
                reconciled("NOT_EXECUTED", usdTransaction()),
                reconciled("UNRESOLVED", usdTransaction()),
                reconciled("COMPLETED", usdTransaction().replace("2600.00", "2400.00"))
        )) {
            reply(200, invalid);
            assertFailure("INVALID_TRANSACTION_RESPONSE", service.reconcilePending());
            assertTrue(service.hasPendingDeposit());
        }
    }

    @Test
    void failedReconciliationPreservesOperation() throws Exception {
        makeUncertain();
        reject(503, "INTERNAL_ERROR");

        assertFailure("INTERNAL_ERROR", service.reconcilePending());
        assertEquals(RECONCILE_PATH, takeRequest().path());
        assertTrue(service.hasPendingDeposit());
        assertFalse(service.isProcessing());
    }

    @Test
    void lateReconciliationResponseDoesNotClearOriginalOperation() throws Exception {
        makeUncertain();
        manager.clear();
        openSession("second-token");

        CountDownLatch release = holdReply(200, reconciled("NOT_EXECUTED", null));
        CompletableFuture<DepositReconciliationResult> future = service.reconcilePending();
        try {
            assertEquals(RECONCILE_PATH, takeRequest().path());
            manager.clear();
            openSession("third-token");
        } finally {
            release.countDown();
        }
        assertFailure("SESSION_CHANGED", future);
        assertTrue(service.hasPendingDeposit());
        assertEquals("third-token", manager.requireSession().token());
    }

    @Test
    void canceledPublicReconciliationStillCompletesInternalBookkeeping() throws Exception {
        makeUncertain();
        CountDownLatch release = holdReply(200, reconciled("COMPLETED", usdTransaction()));
        CompletableFuture<DepositReconciliationResult> future = service.reconcilePending();
        try {
            assertEquals(RECONCILE_PATH, takeRequest().path());
            assertTrue(future.cancel(true));
            assertTrue(service.isProcessing());
        } finally {
            release.countDown();
        }
        awaitIdle();
        assertFalse(service.hasPendingDeposit());
        assertEquals(2, requests.get());
    }

    @Test
    void recoveryWithoutPendingOperationDoesNotCallApi() {
        assertFalse(service.canReconcilePending());
        assertFailure("NO_PENDING_DEPOSIT", service.retryPending());
        assertFailure("NO_PENDING_DEPOSIT", service.reconcilePending());
        assertEquals(0, requests.get());
    }
}