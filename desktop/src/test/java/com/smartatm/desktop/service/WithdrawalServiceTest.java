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

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class WithdrawalServiceTest {

    private HttpServer server;
    private ExecutorService executor;

    private SessionManager manager;
    private WithdrawalService service;

    private final ObjectMapper mapper = new ObjectMapper();

    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicInteger withdrawalRequests = new AtomicInteger();
    private final AtomicInteger reconciliationRequests = new AtomicInteger();

    private static final String WITHDRAWAL_PATH =
            "/api/v1/transactions/withdrawal";

    private static final String RECONCILIATION_PATH =
            WITHDRAWAL_PATH + "/reconcile";

    private CountDownLatch requestReceived;
    private CountDownLatch releaseResponse;

    private volatile int responseStatus;
    private volatile String responseBody;

    private volatile String authorization;
    private volatile String requestMethod;
    private volatile String requestBody;
    private volatile String requestPath;
    private volatile boolean truncateResponse;

    @BeforeEach
    void setUp() throws Exception {

        requests.set(0);
        withdrawalRequests.set(0);
        reconciliationRequests.set(0);
        truncateResponse = false;

        requestReceived = new CountDownLatch(1);
        releaseResponse = new CountDownLatch(0);

        responseStatus = 201;
        responseBody = successUsd();

        manager = new SessionManager();

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        executor = Executors.newCachedThreadPool();

        server.setExecutor(executor);

        server.createContext(
                WITHDRAWAL_PATH,
                this::handleRequest
        );

        server.createContext(
                RECONCILIATION_PATH,
                this::handleRequest
        );

        server.start();

        ApiClient client = new ApiClient(
                "http://127.0.0.1:"
                + server.getAddress().getPort()
                + "/api/v1/"
        );

        service = new WithdrawalService(client, manager);

        openSession("demo-token");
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

            requestPath = exchange.getRequestURI().getPath();

            if (WITHDRAWAL_PATH.equals(requestPath)) {

                withdrawalRequests.incrementAndGet();

            } else if (RECONCILIATION_PATH.equals(requestPath)) {

                reconciliationRequests.incrementAndGet();

            } else {

                exchange.sendResponseHeaders(404, -1);
                return;
            }

            requestMethod = exchange.getRequestMethod();

            authorization = exchange
                    .getRequestHeaders()
                    .getFirst("Authorization");

            requestBody = new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8
            );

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

            if (truncateResponse) {

                // Simulate a response lost after the server accepted
                // the withdrawal request and sent the HTTP headers.
                exchange.getResponseBody().write(body, 0, 1);
                exchange.getResponseBody().flush();
                return;
            }

            exchange.getResponseBody().write(body);

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

        } finally {

            exchange.close();
        }
    }

    private void openSession(String token) {

        openSession(
                token,
                "CUS-000001",
                "**** **** **** 0001"
        );
    }

    private void openSession(
            String token,
            String customerNumber,
            String maskedCardNumber
    ) {

        OffsetDateTime now = OffsetDateTime.now();

        manager.open(new LoginResponse(
                token,
                "Bearer",

                new SessionDto(
                        UUID.nameUUIDFromBytes(
                                token.getBytes(StandardCharsets.UTF_8)
                        ).toString(),
                        "ACTIVE",
                        now,
                        now.plusMinutes(10),
                        600,
                        120,
                        120
                ),

                new CustomerDto(
                        customerNumber,
                        "Demo",
                        "Customer",
                        "Demo Customer"
                ),

                new CardDto(
                        maskedCardNumber,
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
                                "2500.00 USD",
                                "ACTIVE",
                                true
                        ),

                        new AccountDto(
                                2,
                                "****0002",
                                "CURRENT",
                                "CDF",
                                new BigDecimal("5000000.00"),
                                "5000000.00 CDF",
                                "ACTIVE",
                                false
                        )
                )
        ));
    }

    private static String successUsd() {

        return """
                {
                  "success": true,
                  "code": "WITHDRAWAL_SUCCESS",
                  "message": "Withdrawal completed.",
                  "data": {
                    "reference": "TXN-TEST-001",
                    "type": "WITHDRAWAL",
                    "status": "COMPLETED",
                    "account_id": 1,
                    "masked_account_number": "****0001",
                    "currency": "USD",
                    "amount": "100.00",
                    "fee": "0.00",
                    "balance_before": "2500.00",
                    "balance_after": "2400.00",
                    "terminal_code": "ATM-001",
                    "created_at": "2026-12-12T10:00:00+00:00"
                  }
                }
                """;
    }

    private static String successCdf() {

        return successUsd()
                .replace("\"account_id\": 1", "\"account_id\": 2")
                .replace("****0001", "****0002")
                .replace("\"USD\"", "\"CDF\"")
                .replace("\"100.00\"", "\"50000.00\"")
                .replace("\"2500.00\"", "\"5000000.00\"")
                .replace("\"2400.00\"", "\"4950000.00\"");
    }

    private void reject(int status, String code) {

        responseStatus = status;

        responseBody = """
                {
                  "success": false,
                  "code": "%s",
                  "message": "Request rejected."
                }
                """.formatted(code);
    }

    private CompletableFuture<TransactionDto> withdrawUsd() {

        return service.withdraw(
                1,
                new BigDecimal("100.00")
        );
    }

    private static <T> T await(
            CompletableFuture<T> future
    ) {

        return future
                .orTimeout(15, TimeUnit.SECONDS)
                .join();
    }

    private void assertFailure(
            String code,
            CompletableFuture<?> future
    ) {

        CompletionException exception = assertThrows(
                CompletionException.class,
                () -> await(future)
        );

        ApiException error = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(code, error.getCode());
    }

    private JsonNode requestJson() throws Exception {

        return mapper.readTree(requestBody);
    }

    @Test
    void usdWithdrawalIsCompleted() {

        TransactionDto transaction = await(withdrawUsd());

        assertTrue(transaction.isCompleted());
        assertTrue(transaction.isWithdrawal());

        assertEquals("USD", transaction.currency());

        assertEquals(
                new BigDecimal("100.00"),
                transaction.amount()
        );

        assertEquals(
                new BigDecimal("2400.00"),
                transaction.balanceAfter()
        );

        assertFalse(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());
        assertEquals(1, requests.get());
    }

    @Test
    void cdfWithdrawalIsCompleted() {

        responseBody = successCdf();

        TransactionDto transaction = await(
                service.withdraw(
                        2,
                        new BigDecimal("50000.00")
                )
        );

        assertEquals("CDF", transaction.currency());

        assertEquals(
                new BigDecimal("4950000.00"),
                transaction.balanceAfter()
        );
    }

    @Test
    void http200ReplayIsAccepted() {

        responseStatus = 200;

        assertTrue(await(withdrawUsd()).isCompleted());
    }

    @Test
    void requestContainsCorrectBearerToken() {

        await(withdrawUsd());

        assertEquals("POST", requestMethod);
        assertEquals("Bearer demo-token", authorization);
    }

    @Test
    void requestContainsCorrectPayload() throws Exception {

        await(withdrawUsd());

        JsonNode json = requestJson();

        assertEquals(1, json.get("account_id").asLong());

        assertTrue(json.get("amount").isTextual());

        assertEquals(
                "100.00",
                json.get("amount").asText()
        );

        assertDoesNotThrow(() ->
                java.util.UUID.fromString(
                        json.get("idempotency_key").asText()
                )
        );
    }

    @Test
    void invalidAmountDoesNotCallApi() {

        assertFailure(
                "INVALID_WITHDRAWAL_AMOUNT",
                service.withdraw(1, new BigDecimal("25"))
        );

        assertEquals(0, requests.get());
        assertFalse(service.hasPendingWithdrawal());
    }

    @Test
    void foreignAccountDoesNotCallApi() {

        assertFailure(
                "ACCOUNT_NOT_FOUND",
                service.withdraw(999, new BigDecimal("100"))
        );

        assertEquals(0, requests.get());
    }

    @Test
    void missingSessionDoesNotCallApi() {

        manager.clear();

        assertFailure(
                "UNAUTHENTICATED",
                withdrawUsd()
        );

        assertEquals(0, requests.get());
    }

    @Test
    void insufficientBalanceReleasesPendingRequest() {

        reject(409, "INSUFFICIENT_BALANCE");

        assertFailure(
                "INSUFFICIENT_BALANCE",
                withdrawUsd()
        );

        assertFalse(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());
    }

    @Test
    void simultaneousWithdrawalIsRejected()
            throws Exception {

        releaseResponse = new CountDownLatch(1);

        var first = withdrawUsd();

        assertTrue(
                requestReceived.await(5, TimeUnit.SECONDS)
        );

        assertTrue(service.isProcessing());

        assertFailure(
                "WITHDRAWAL_IN_PROGRESS",
                withdrawUsd()
        );

        assertEquals(1, requests.get());

        releaseResponse.countDown();

        assertTrue(await(first).isCompleted());
    }

    @Test
    void serverErrorPreservesPendingRequest() {

        reject(500, "INTERNAL_ERROR");

        assertFailure(
                "INTERNAL_ERROR",
                withdrawUsd()
        );

        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());
    }

    @Test
    void retryReusesOriginalIdempotencyKey()
            throws Exception {

        reject(500, "INTERNAL_ERROR");

        assertFailure(
                "INTERNAL_ERROR",
                withdrawUsd()
        );

        String originalPayload = requestBody;

        responseStatus = 200;
        responseBody = successUsd();

        TransactionDto transaction = await(
                service.retryPending()
        );

        assertTrue(transaction.isCompleted());

        assertEquals(
                mapper.readTree(originalPayload),
                requestJson()
        );

        assertEquals(2, requests.get());
        assertFalse(service.hasPendingWithdrawal());
    }

    @Test
    void newWithdrawalIsBlockedWhilePending() {

        reject(500, "INTERNAL_ERROR");

        assertFailure(
                "INTERNAL_ERROR",
                withdrawUsd()
        );

        assertFailure(
                "WITHDRAWAL_PENDING",
                withdrawUsd()
        );

        assertEquals(1, requests.get());
    }

    @Test
    void invalidTransactionResponseIsRejected() {

        responseBody = successUsd()
                .replace("2400.00", "9999.00");

        assertFailure(
                "INVALID_TRANSACTION_RESPONSE",
                withdrawUsd()
        );

        assertTrue(service.hasPendingWithdrawal());
    }

    @Test
    void mismatchedCurrencyIsRejected() {

        responseBody = successUsd()
                .replace("\"USD\"", "\"CDF\"");

        assertFailure(
                "INVALID_TRANSACTION_RESPONSE",
                withdrawUsd()
        );

        assertTrue(service.hasPendingWithdrawal());
    }

    @Test
    void rejectionDuringRetryPreservesUncertainty() {

        reject(500, "INTERNAL_ERROR");

        assertFailure(
                "INTERNAL_ERROR",
                withdrawUsd()
        );

        reject(409, "INSUFFICIENT_BALANCE");

        assertFailure(
                "INSUFFICIENT_BALANCE",
                service.retryPending()
        );

        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());
    }

    @Test
    void retryAfterSessionReplacementIsRejected() {

        reject(500, "INTERNAL_ERROR");

        assertFailure(
                "INTERNAL_ERROR",
                withdrawUsd()
        );

        manager.clear();

        openSession("another-token");

        assertFailure(
                "WITHDRAWAL_RECONCILIATION_REQUIRED",
                service.retryPending()
        );

        assertEquals(1, requests.get());
        assertTrue(service.hasPendingWithdrawal());
    }

    @Test
    void lateResponseAfterSessionReplacementIsRejected()
            throws Exception {

        releaseResponse = new CountDownLatch(1);

        var future = withdrawUsd();

        assertTrue(
                requestReceived.await(5, TimeUnit.SECONDS)
        );

        manager.clear();

        openSession("another-token");

        releaseResponse.countDown();

        assertFailure("SESSION_CHANGED", future);

        assertTrue(service.hasPendingWithdrawal());

        assertEquals(
                "another-token",
                manager.requireSession().token()
        );
    }

    @Test
    void retryWithoutPendingRequestIsRejected() {

        assertFailure(
                "NO_PENDING_WITHDRAWAL",
                service.retryPending()
        );

        assertEquals(0, requests.get());
    }

    @Test
    void networkFailurePreservesPendingRequest() {

        server.stop(0);

        assertFailure(
                "NETWORK_ERROR",
                withdrawUsd()
        );

        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());
    }

    /*
     * Phase 03.2.C - Correctif 01.B
     * Reconciliation HTTP tests.
     */

    private JsonNode prepareUncertainWithdrawal() throws Exception {

        reject(500, "INTERNAL_ERROR");

        assertFailure(
                "INTERNAL_ERROR",
                withdrawUsd()
        );

        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());

        JsonNode originalPayload = requestJson();

        manager.clear();
        openSession("recovery-token");

        assertTrue(service.canReconcilePending());

        return originalPayload;
    }

    private void reconciliationResponse(
            String status,
            JsonNode transaction
    ) {

        var envelope = mapper.createObjectNode();

        envelope.put("success", true);
        envelope.put("code", "WITHDRAWAL_RECONCILED");
        envelope.put("message", "Withdrawal reconciliation completed.");

        var data = envelope.putObject("data");

        data.put("status", status);

        if (transaction == null) {
            data.putNull("transaction");
        } else {
            data.set("transaction", transaction);
        }

        responseStatus = 200;
        responseBody = envelope.toString();
    }

    @Test
    void lostWithdrawalResponseCanBeReconciledUsingOriginalIdentity()
            throws Exception {

        String originalSessionUuid =
                manager.requireSession().session().uuid();

        // The fake server sends a 201 response with an incomplete body.
        // The desktop cannot know whether the debit was committed.
        truncateResponse = true;

        CompletionException failure = assertThrows(
                CompletionException.class,
                () -> await(withdrawUsd())
        );

        assertInstanceOf(ApiException.class, failure.getCause());

        assertEquals(1, withdrawalRequests.get());
        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());

        JsonNode original = requestJson();

        truncateResponse = false;

        manager.clear();
        openSession("recovery-token");

        assertTrue(service.canReconcilePending());

        reconciliationResponse(
                "COMPLETED",
                mapper.readTree(successUsd()).get("data")
        );

        WithdrawalReconciliationResult result =
                await(service.reconcilePending());

        assertTrue(result.isCompleted());
        assertEquals(
                "TXN-TEST-001",
                result.transaction().reference()
        );

        JsonNode recovered = requestJson();

        assertEquals(original.get("idempotency_key"),
                recovered.get("idempotency_key"));

        assertEquals(original.get("account_id"),
                recovered.get("account_id"));

        assertEquals(original.get("amount"),
                recovered.get("amount"));

        assertEquals(originalSessionUuid,
                recovered.get("original_session_uuid").asText());

        assertEquals("Bearer recovery-token", authorization);
        assertEquals("POST", requestMethod);
        assertEquals(RECONCILIATION_PATH, requestPath);

        assertEquals(1, withdrawalRequests.get());
        assertEquals(1, reconciliationRequests.get());
        assertEquals(2, requests.get());

        assertFalse(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());
    }

    @Test
    void notExecutedReconciliationAllowsNewWithdrawal()
            throws Exception {

        JsonNode original = prepareUncertainWithdrawal();

        reconciliationResponse("NOT_EXECUTED", null);

        WithdrawalReconciliationResult result =
                await(service.reconcilePending());

        assertTrue(result.isNotExecuted());
        assertNull(result.transaction());

        assertFalse(service.hasPendingWithdrawal());
        assertFalse(service.canReconcilePending());
        assertFalse(service.isProcessing());

        assertEquals(1, withdrawalRequests.get());
        assertEquals(1, reconciliationRequests.get());

        responseStatus = 201;
        responseBody = successUsd();

        assertTrue(await(withdrawUsd()).isCompleted());

        assertNotEquals(
                original.get("idempotency_key"),
                requestJson().get("idempotency_key")
        );

        assertEquals(2, withdrawalRequests.get());
        assertEquals(1, reconciliationRequests.get());
    }

    @Test
    void unresolvedReconciliationPreservesPendingWithdrawal()
            throws Exception {

        prepareUncertainWithdrawal();

        reconciliationResponse("UNRESOLVED", null);

        WithdrawalReconciliationResult result =
                await(service.reconcilePending());

        assertTrue(result.isUnresolved());
        assertNull(result.transaction());

        assertTrue(service.hasPendingWithdrawal());
        assertTrue(service.canReconcilePending());
        assertFalse(service.isProcessing());

        assertFailure(
                "WITHDRAWAL_PENDING",
                withdrawUsd()
        );

        assertEquals(1, withdrawalRequests.get());
        assertEquals(1, reconciliationRequests.get());

        JsonNode originalVerification = requestJson();

        reconciliationResponse("NOT_EXECUTED", null);

        assertTrue(
                await(service.reconcilePending()).isNotExecuted()
        );

        assertEquals(originalVerification, requestJson());
        assertEquals(1, withdrawalRequests.get());
        assertEquals(2, reconciliationRequests.get());
        assertFalse(service.hasPendingWithdrawal());
    }

    @Test
    void failedReconciliationPreservesPendingAndReusesRequest()
            throws Exception {

        prepareUncertainWithdrawal();

        reject(503, "INTERNAL_ERROR");

        assertFailure(
                "INTERNAL_ERROR",
                service.reconcilePending()
        );

        JsonNode firstVerification = requestJson();

        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());

        reconciliationResponse("NOT_EXECUTED", null);

        assertTrue(
                await(service.reconcilePending()).isNotExecuted()
        );

        assertEquals(firstVerification, requestJson());
        assertEquals(1, withdrawalRequests.get());
        assertEquals(2, reconciliationRequests.get());

        assertFalse(service.hasPendingWithdrawal());
    }

    @Test
    void invalidReconciliationResponsesDoNotClearPendingWithdrawal()
            throws Exception {

        prepareUncertainWithdrawal();

        JsonNode validTransaction =
                mapper.readTree(successUsd()).get("data");

        reconciliationResponse("COMPLETED", null);

        assertFailure(
                "INVALID_TRANSACTION_RESPONSE",
                service.reconcilePending()
        );

        assertTrue(service.hasPendingWithdrawal());

        reconciliationResponse("NOT_EXECUTED", validTransaction);

        assertFailure(
                "INVALID_TRANSACTION_RESPONSE",
                service.reconcilePending()
        );

        assertTrue(service.hasPendingWithdrawal());

        reconciliationResponse("UNRESOLVED", validTransaction);

        assertFailure(
                "INVALID_TRANSACTION_RESPONSE",
                service.reconcilePending()
        );

        assertTrue(service.hasPendingWithdrawal());

        reconciliationResponse("UNKNOWN", null);

        assertFailure(
                "INVALID_TRANSACTION_RESPONSE",
                service.reconcilePending()
        );

        assertTrue(service.hasPendingWithdrawal());

        JsonNode mismatchedTransaction =
                mapper.readTree(
                        successUsd().replace(
                                "\"USD\"",
                                "\"CDF\""
                        )
                ).get("data");

        reconciliationResponse(
                "COMPLETED",
                mismatchedTransaction
        );

        assertFailure(
                "INVALID_TRANSACTION_RESPONSE",
                service.reconcilePending()
        );

        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());

        assertEquals(1, withdrawalRequests.get());
        assertEquals(5, reconciliationRequests.get());
    }

    @Test
    void foreignCustomerOrCardCannotReconcilePendingWithdrawal()
            throws Exception {

        prepareUncertainWithdrawal();

        // Same masked card digits and account IDs, but another customer.
        manager.clear();

        openSession(
                "foreign-customer-token",
                "CUS-000002",
                "**** **** **** 0001"
        );

        assertFalse(service.canReconcilePending());

        assertFailure(
                "WITHDRAWAL_RECONCILIATION_UNAVAILABLE",
                service.reconcilePending()
        );

        // Same customer, but another card.
        manager.clear();

        openSession(
                "foreign-card-token",
                "CUS-000001",
                "**** **** **** 9999"
        );

        assertFalse(service.canReconcilePending());

        assertFailure(
                "WITHDRAWAL_RECONCILIATION_UNAVAILABLE",
                service.reconcilePending()
        );

        assertEquals(1, withdrawalRequests.get());
        assertEquals(0, reconciliationRequests.get());

        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());

        manager.clear();
        openSession("legitimate-token");

        assertTrue(service.canReconcilePending());

        reconciliationResponse("NOT_EXECUTED", null);

        assertTrue(
                await(service.reconcilePending()).isNotExecuted()
        );

        assertFalse(service.hasPendingWithdrawal());
    }

    @Test
    void lateReconciliationResponseCannotResolveAnotherSession()
            throws Exception {

        prepareUncertainWithdrawal();

        reconciliationResponse("NOT_EXECUTED", null);

        requestReceived = new CountDownLatch(1);
        releaseResponse = new CountDownLatch(1);

        var future = service.reconcilePending();

        assertTrue(
                requestReceived.await(5, TimeUnit.SECONDS)
        );

        manager.clear();
        openSession("replacement-token");

        releaseResponse.countDown();

        assertFailure("SESSION_CHANGED", future);

        assertTrue(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());

        assertEquals(
                "replacement-token",
                manager.requireSession().token()
        );

        assertTrue(
                await(service.reconcilePending()).isNotExecuted()
        );

        assertFalse(service.hasPendingWithdrawal());
        assertEquals(1, withdrawalRequests.get());
        assertEquals(2, reconciliationRequests.get());
    }

    @Test
    void simultaneousReconciliationAndWithdrawalAreRejected()
            throws Exception {

        prepareUncertainWithdrawal();

        reconciliationResponse("NOT_EXECUTED", null);

        requestReceived = new CountDownLatch(1);
        releaseResponse = new CountDownLatch(1);

        var future = service.reconcilePending();

        assertTrue(
                requestReceived.await(5, TimeUnit.SECONDS)
        );

        assertTrue(service.isProcessing());

        assertFailure(
                "WITHDRAWAL_IN_PROGRESS",
                service.reconcilePending()
        );

        assertFailure(
                "WITHDRAWAL_IN_PROGRESS",
                withdrawUsd()
        );

        assertEquals(1, withdrawalRequests.get());
        assertEquals(1, reconciliationRequests.get());

        releaseResponse.countDown();

        assertTrue(await(future).isNotExecuted());
        assertFalse(service.hasPendingWithdrawal());
        assertFalse(service.isProcessing());
    }

    @Test
    void reconciliationWithoutPendingWithdrawalDoesNotCallApi() {

        assertFalse(service.canReconcilePending());

        assertFailure(
                "NO_PENDING_WITHDRAWAL",
                service.reconcilePending()
        );

        assertEquals(0, requests.get());
        assertFalse(service.isProcessing());
    }

    @Test
    void cdfWithdrawalCanBeReconciledAfterNewLogin()
            throws Exception {

        reject(500, "INTERNAL_ERROR");

        assertFailure(
                "INTERNAL_ERROR",
                service.withdraw(
                        2,
                        new BigDecimal("50000.00")
                )
        );

        manager.clear();
        openSession("cdf-recovery-token");

        assertTrue(service.canReconcilePending());

        reconciliationResponse(
                "COMPLETED",
                mapper.readTree(successCdf()).get("data")
        );

        WithdrawalReconciliationResult result =
                await(service.reconcilePending());

        assertTrue(result.isCompleted());

        assertEquals("CDF", result.transaction().currency());

        assertEquals(
                new BigDecimal("50000.00"),
                result.transaction().amount()
        );

        assertEquals(2, requestJson().get("account_id").asLong());
        assertEquals("50000.00", requestJson().get("amount").asText());

        assertEquals(1, withdrawalRequests.get());
        assertEquals(1, reconciliationRequests.get());
        assertFalse(service.hasPendingWithdrawal());
    }
}
