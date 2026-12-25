/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.smartatm.desktop.config.DepositRules;
import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.dto.DepositReconciliationRequest;
import com.smartatm.desktop.dto.DepositReconciliationResult;
import com.smartatm.desktop.dto.DepositRequest;
import com.smartatm.desktop.dto.TransactionDto;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionManager;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class DepositService {

    private static final String ENDPOINT = "transactions/deposit";
    private static final String RECONCILIATION_ENDPOINT =
            "transactions/deposit/reconcile";

    private final ApiClient apiClient;
    private final SessionManager sessionManager;

    // All mutable operation state is protected by this service's monitor.
    private boolean processing;
    private PendingDeposit pending;
    private boolean pendingUncertain;

    public DepositService(ApiClient apiClient, SessionManager sessionManager) {
        this.apiClient = Objects.requireNonNull(apiClient);
        this.sessionManager = Objects.requireNonNull(sessionManager);
    }

    public synchronized boolean isProcessing() {
        return processing;
    }

    public synchronized boolean hasPendingDeposit() {
        return pending != null;
    }

    public synchronized CompletableFuture<TransactionDto> deposit(
            long accountId, BigDecimal amount
    ) {
        if (processing) {
            return failed("DEPOSIT_IN_PROGRESS", "A deposit is in progress.");
        }

        if (pending != null) {
            return failed(
                    "DEPOSIT_PENDING",
                    "A previous deposit must be resolved first."
            );
        }

        try {
            BankingSession session;
            long generation;

            synchronized (sessionManager) {
                session = sessionManager.requireSession();
                generation = sessionManager.generation();
            }

            AccountDto account = requireAccount(session, accountId);

            DepositRules rules = DepositRules.forCurrency(account.currency());

            if (!rules.isValidAmount(amount)) {
                return failedFuture(
                        422,
                        "INVALID_DEPOSIT_AMOUNT",
                        "Invalid deposit amount."
                );
            }

            DepositRequest request = DepositRequest.create(accountId, amount);

            pending = new PendingDeposit(
                    request,
                    generation,
                    session.session().uuid(),
                    session.customer().customerNumber(),
                    session.card().maskedNumber(),
                    session.terminal().code(),
                    account.currency(),
                    account.maskedNumber()
            );
            pendingUncertain = false;

            return execute(session, account, request);

        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(exception);
        }
    }

    /**
     * Explicitly replay the original request with its original UUID.
     * Never use this method to verify an operation after reauthentication.
     */
    public synchronized CompletableFuture<TransactionDto> retryPending() {
        if (processing) {
            return failed("DEPOSIT_IN_PROGRESS", "A deposit is in progress.");
        }

        if (pending == null) {
            return failed("NO_PENDING_DEPOSIT", "There is no pending deposit.");
        }

        try {
            BankingSession session;
            long generation;

            synchronized (sessionManager) {
                session = sessionManager.requireSession();
                generation = sessionManager.generation();
            }

            if (pending.generation() != generation
                    || !Objects.equals(pending.sessionUuid(), session.session().uuid())
                    || !pending.matches(session)) {
                return failed(
                        "DEPOSIT_RECONCILIATION_REQUIRED",
                        "The original banking session is no longer active."
                );
            }

            AccountDto account = requirePendingAccount(session, pending);

            return execute(session, account, pending.request());

        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(exception);
        }
    }

    /**
     * Return only whether recovery is available, never the stored operation
     * or its identifying data.
     */
    public synchronized boolean canReconcilePending() {
        if (pending == null) {
            return false;
        }

        try {
            BankingSession session = sessionManager.requireSession();
            requirePendingAccount(session, pending);
            return true;

        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * Read-only financial reconciliation. It may be used in the original
     * session or after reauthentication with the same card and terminal.
     */
    public synchronized CompletableFuture<DepositReconciliationResult>
            reconcilePending() {

        if (processing) {
            return failed("DEPOSIT_IN_PROGRESS", "A deposit is in progress.");
        }

        if (pending == null) {
            return failed("NO_PENDING_DEPOSIT", "There is no pending deposit.");
        }

        try {
            BankingSession session = sessionManager.requireSession();
            PendingDeposit original = pending;
            AccountDto account = requirePendingAccount(session, original);

            DepositReconciliationRequest request =
                    new DepositReconciliationRequest(
                            original.sessionUuid(),
                            original.request().accountId(),
                            original.request().amount(),
                            original.request().idempotencyKey()
                    );

            processing = true;

            CompletableFuture<DepositReconciliationResult> operation;

            try {
                operation = apiClient.post(
                        RECONCILIATION_ENDPOINT,
                        request,
                        session.token(),
                        new TypeReference<
                                ApiResponse<DepositReconciliationResult>
                        >() {}
                ).thenApply(response -> {
                    DepositReconciliationResult result =
                            validateReconciliationResponse(
                                    response, session, account, original.request()
                            );

                    sessionManager.requireCurrentSession(session);
                    return result;
                });

            } catch (RuntimeException exception) {
                operation = CompletableFuture.failedFuture(exception);
            }

            // A failed/invalid response or UNRESOLVED must preserve the request.
            return detachedFuture(
                    operation.whenComplete((result, error) -> {
                        synchronized (this) {
                            processing = false;
                            if (error == null
                                    && result != null
                                    && result.isResolved()) {

                                clearPendingDeposit();
                            }
                        }
                    })
            );

        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(exception);
        }
    }

    private CompletableFuture<TransactionDto> execute(
            BankingSession session,
            AccountDto account,
            DepositRequest request
    ) {
        processing = true;

        CompletableFuture<TransactionDto> operation;

        try {
            operation = apiClient.post(
                    ENDPOINT,
                    request,
                    session.token(),
                    new TypeReference<ApiResponse<TransactionDto>>() {}
            ).thenApply(response -> {
                TransactionDto transaction =
                        validateResponse(response, session, account, request);

                sessionManager.requireCurrentSession(session);
                return transaction;
            });

        } catch (RuntimeException exception) {
            operation = CompletableFuture.failedFuture(exception);
        }

        return detachedFuture(
                operation.whenComplete((transaction, error) -> {

                    synchronized (this) {

                        processing = false;
                        if (error == null
                                || (!pendingUncertain
                                && isDefinitiveRejection(error))) {
                            clearPendingDeposit();
                        } else {
                            pendingUncertain = true;
                        }
                    }
                })
        );
    }

    private AccountDto requireAccount(BankingSession session, long accountId) {
        return session.accounts()
                .stream()
                .filter(account -> account.id() == accountId)
                .filter(account -> "ACTIVE".equals(account.status()))
                .findFirst()
                .orElseThrow(() -> new ApiException(
                        404, "ACCOUNT_NOT_FOUND", "Bank account not found.", Map.of()
                ));
    }

    private AccountDto requirePendingAccount(
            BankingSession session, PendingDeposit original
    ) {
        if (!original.matches(session)) {
            throw reconciliationUnavailable();
        }

        return session.accounts()
                .stream()
                .filter(account -> account.id() == original.request().accountId())
                .filter(account -> "ACTIVE".equals(account.status()))
                .filter(account -> Objects.equals(account.currency(), original.currency()))
                .filter(account -> Objects.equals(account.maskedNumber(), original.maskedAccountNumber()))
                .findFirst()
                .orElseThrow(this::reconciliationUnavailable);
    }

    private ApiException reconciliationUnavailable() {
        return new ApiException(
                409,
                "DEPOSIT_RECONCILIATION_UNAVAILABLE",
                "Deposit reconciliation unavailable.",
                Map.of()
        );
    }

    private TransactionDto validateResponse(
            ApiResponse<TransactionDto> response,
            BankingSession session,
            AccountDto account,
            DepositRequest request
    ) {
        if (response == null
                || !response.success()
                || !"DEPOSIT_SUCCESS".equals(response.code())) {
            throw invalidResponse();
        }

        return validateTransaction(response.data(), session, account, request);
    }

    private TransactionDto validateTransaction(
            TransactionDto transaction,
            BankingSession session,
            AccountDto account,
            DepositRequest request
    ) {
        if (transaction == null
                || !transaction.isCompleted()
                || !"DEPOSIT".equals(transaction.type())
                || transaction.reference() == null
                || transaction.reference().isBlank()
                || transaction.accountId() != request.accountId()
                || !Objects.equals(transaction.currency(), account.currency())
                || !Objects.equals(transaction.maskedAccountNumber(), account.maskedNumber())
                || !Objects.equals(transaction.terminalCode(), session.terminal().code())
                || transaction.createdAt() == null
                || !isMoney(transaction.amount())
                || !isMoney(transaction.fee())
                || !isMoney(transaction.balanceBefore())
                || !isMoney(transaction.balanceAfter())) {
            throw invalidResponse();
        }

        BigDecimal amount = new BigDecimal(request.amount());

        if (transaction.amount().compareTo(amount) != 0
                || transaction.fee().compareTo(amount) >= 0
                || transaction.balanceBefore()
                        .add(amount)
                        .subtract(transaction.fee())
                        .compareTo(transaction.balanceAfter()) != 0) {
            throw invalidResponse();
        }

        return transaction;
    }

    private static boolean isMoney(BigDecimal value) {
        return value != null
                && value.signum() >= 0
                && value.stripTrailingZeros().scale() <= 2;
    }

    private DepositReconciliationResult validateReconciliationResponse(
            ApiResponse<DepositReconciliationResult> response,
            BankingSession session,
            AccountDto account,
            DepositRequest request
    ) {
        if (response == null
                || !response.success()
                || !"DEPOSIT_RECONCILED".equals(response.code())
                || response.data() == null) {
            throw invalidResponse();
        }

        DepositReconciliationResult result = response.data();

        if (result.isCompleted()) {
            validateTransaction(result.transaction(), session, account, request);

        } else if (result.isNotExecuted() || result.isUnresolved()) {
            if (result.transaction() != null) {
                throw invalidResponse();
            }

        } else {
            throw invalidResponse();
        }

        return result;
    }

    private boolean isDefinitiveRejection(Throwable error) {
        Throwable cause = error;

        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }

        if (!(cause instanceof ApiException exception)
                || exception.getCode() == null) {
            return false;
        }

        // Only well-defined first-attempt business rejections with the
        // expected HTTP status prove that no deposit has been executed.
        return switch (exception.getCode()) {
            case "INVALID_DEPOSIT_AMOUNT", "VALIDATION_ERROR", "UNSUPPORTED_CURRENCY" ->
                    exception.getStatusCode() == 422;
            case "ACCOUNT_NOT_FOUND" -> exception.getStatusCode() == 404;
            case "ACCOUNT_INACTIVE" -> exception.getStatusCode() == 409;
            default -> false;
        };
    }

    private ApiException invalidResponse() {
        return new ApiException(
                200,
                "INVALID_TRANSACTION_RESPONSE",
                "The deposit response could not be verified.",
                Map.of()
        );
    }

    private <T> CompletableFuture<T> failed(String code, String message) {
        return failedFuture(409, code, message);
    }

    private <T> CompletableFuture<T> failedFuture(
            int statusCode, String code, String message
    ) {
        return CompletableFuture.failedFuture(
                new ApiException(statusCode, code, message, Map.of())
        );
    }

    private void clearPendingDeposit() {
        pending = null;
        pendingUncertain = false;
    }

    private record PendingDeposit(
            DepositRequest request,
            long generation,
            String sessionUuid,
            String customerNumber,
            String maskedCardNumber,
            String terminalCode,
            String currency,
            String maskedAccountNumber
    ) {
        private boolean matches(BankingSession session) {
            return Objects.equals(customerNumber, session.customer().customerNumber())
                    && Objects.equals(maskedCardNumber, session.card().maskedNumber())
                    && Objects.equals(terminalCode, session.terminal().code());
        }
    }

    private static <T> CompletableFuture<T> detachedFuture(
        CompletableFuture<T> internal
    ) {

        CompletableFuture<T> publicFuture =
                new CompletableFuture<>();

        internal.whenComplete((result, error) -> {
            if (error == null) {
                publicFuture.complete(result);
            } else {
                publicFuture.completeExceptionally(error);
            }
        });

        return publicFuture;
    }
}
