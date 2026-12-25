/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.smartatm.desktop.config.WithdrawalRules;
import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.dto.TransactionDto;
import com.smartatm.desktop.dto.WithdrawalRequest;
import com.smartatm.desktop.dto.WithdrawalReconciliationRequest;
import com.smartatm.desktop.dto.WithdrawalReconciliationResult;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionManager;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class WithdrawalService {

    private static final String ENDPOINT =
            "transactions/withdrawal";
    private static final String RECONCILIATION_ENDPOINT =
        "transactions/withdrawal/reconcile";

    private final ApiClient apiClient;
    private final SessionManager sessionManager;

    private boolean processing;

    private WithdrawalRequest pendingRequest;
    private long pendingGeneration;

    private boolean pendingUncertain;

    public WithdrawalService(
            ApiClient apiClient,
            SessionManager sessionManager
    ) {
        this.apiClient = Objects.requireNonNull(apiClient);
        this.sessionManager = Objects.requireNonNull(sessionManager);
    }

    public synchronized boolean isProcessing() {
        return processing;
    }

    public synchronized boolean hasPendingWithdrawal() {
        return pendingRequest != null;
    }

    public synchronized CompletableFuture<TransactionDto> withdraw(
            long accountId,
            BigDecimal amount
    ) {

        if (processing) {
            return failed(
                    "WITHDRAWAL_IN_PROGRESS",
                    "A withdrawal is already in progress."
            );
        }

        if (pendingRequest != null) {
            return failed(
                    "WITHDRAWAL_PENDING",
                    "A previous withdrawal must be resolved first."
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

            WithdrawalRules rules =
                    WithdrawalRules.forCurrency(account.currency());

            if (!rules.isValidAmount(amount)) {
                return failed(
                        "INVALID_WITHDRAWAL_AMOUNT",
                        "Invalid withdrawal amount."
                );
            }

            WithdrawalRequest request =
                    WithdrawalRequest.create(accountId, amount);

            pendingIdentity = new PendingIdentity(
                    session.session().uuid(),
                    session.customer().customerNumber(),
                    session.card().maskedNumber(),
                    session.terminal().code()
            );

            pendingRequest = request;
            pendingGeneration = generation;
            pendingUncertain = false;

            return execute(session, account, request);

        } catch (RuntimeException exception) {

            return CompletableFuture.failedFuture(exception);
        }
    }

    public synchronized boolean canReconcilePending() {

        if (pendingRequest == null || pendingIdentity == null) {
            return false;
        }

        try {

            BankingSession session =
                    sessionManager.requireSession();

            return pendingIdentity.matches(session)

                    && session.accounts()
                            .stream()
                            .anyMatch(account ->
                                    account.id()
                                    == pendingRequest.accountId()

                                    && "ACTIVE".equals(
                                            account.status()
                                    )
                            );

        } catch (RuntimeException exception) {

            return false;
        }
    }

    public synchronized CompletableFuture<TransactionDto> retryPending() {

        if (processing) {
            return failed(
                    "WITHDRAWAL_IN_PROGRESS",
                    "A withdrawal is already in progress."
            );
        }

        if (pendingRequest == null) {
            return failed(
                    "NO_PENDING_WITHDRAWAL",
                    "There is no pending withdrawal."
            );
        }

        try {

            BankingSession session;
            long generation;

            synchronized (sessionManager) {
                session = sessionManager.requireSession();
                generation = sessionManager.generation();
            }


            if (pendingGeneration != generation) {
                return failed(
                        "WITHDRAWAL_RECONCILIATION_REQUIRED",
                        "The original banking session is no longer active."
                );
            }

            AccountDto account = requireAccount(
                    session,
                    pendingRequest.accountId()
            );

            return execute(session, account, pendingRequest);

        } catch (RuntimeException exception) {

            return CompletableFuture.failedFuture(exception);
        }
    }

    private CompletableFuture<TransactionDto> execute(
            BankingSession session,
            AccountDto account,
            WithdrawalRequest request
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

                TransactionDto transaction = validateResponse(
                        response,
                        session,
                        account,
                        request
                );

                sessionManager.requireCurrentSession(session);

                return transaction;
            });

        } catch (RuntimeException exception) {

            operation = CompletableFuture.failedFuture(exception);
        }

        return operation.whenComplete((transaction, error) -> {

            synchronized (this) {

                processing = false;

                if (error == null) {

                    clearPendingWithdrawal();

                } else if (
                        !pendingUncertain
                        && isDefinitiveRejection(error)
                ) {

                    clearPendingWithdrawal();

                } else {

                    pendingUncertain = true;
                }
            }

        }).copy();
    }

    private record PendingIdentity(
            String sessionUuid,
            String customerNumber,
            String maskedCardNumber,
            String terminalCode

    ) {

        boolean matches(BankingSession session) {

            return Objects.equals(
                    customerNumber,
                    session.customer().customerNumber()
            ) && Objects.equals(
                    maskedCardNumber,
                    session.card().maskedNumber()
            ) && Objects.equals(
                    terminalCode,
                    session.terminal().code()
            );
        }
    }

    private PendingIdentity pendingIdentity;

    private AccountDto requireAccount(
            BankingSession session,
            long accountId
    ) {

        return session.accounts()
                .stream()
                .filter(account -> account.id() == accountId)
                .filter(account -> "ACTIVE".equals(account.status()))
                .findFirst()
                .orElseThrow(() -> new ApiException(
                        404,
                        "ACCOUNT_NOT_FOUND",
                        "Bank account not found.",
                        Map.of()
                ));
    }

    private TransactionDto validateResponse(
            ApiResponse<TransactionDto> response,
            BankingSession session,
            AccountDto account,
            WithdrawalRequest request
    ) {

        if (response == null
                || !response.success()
                || !"WITHDRAWAL_SUCCESS".equals(response.code())
                || response.data() == null) {

            throw invalidResponse();
        }

        return validateTransaction(
                response.data(),
                session,
                account,
                request
        );
    }

    private TransactionDto validateTransaction(
        TransactionDto transaction,
        BankingSession session,
        AccountDto account,
        WithdrawalRequest request
    ) {

        if (transaction == null
                || !transaction.isCompleted()
                || !transaction.isWithdrawal()
                || transaction.reference() == null
                || transaction.reference().isBlank()
                || transaction.accountId() != request.accountId()
                || !Objects.equals(
                        transaction.currency(),
                        account.currency()
                )
                || !Objects.equals(
                        transaction.maskedAccountNumber(),
                        account.maskedNumber()
                )
                || !Objects.equals(
                        transaction.terminalCode(),
                        session.terminal().code()
                )
                || transaction.createdAt() == null
                || transaction.amount() == null
                || transaction.fee() == null
                || transaction.balanceBefore() == null
                || transaction.balanceAfter() == null) {

            throw invalidResponse();
        }

        if (transaction.amount().compareTo(
                new BigDecimal(request.amount())
        ) != 0
                || transaction.fee().signum() < 0
                || transaction.balanceBefore().signum() < 0
                || transaction.balanceAfter().signum() < 0
                || transaction.balanceBefore()
                        .subtract(transaction.totalDebit())
                        .compareTo(transaction.balanceAfter()) != 0) {

            throw invalidResponse();
        }

        return transaction;
    }

    private boolean isDefinitiveRejection(Throwable error) {

        Throwable cause = error;

        while (cause instanceof CompletionException
                && cause.getCause() != null) {

            cause = cause.getCause();
        }

        if (!(cause instanceof ApiException exception)) {
            return false;
        }

        // Only explicitly recognised business rejections.
        // Authentication failures during a retry do not prove
        // that the original withdrawal was never completed.
        return switch (exception.getCode()) {

            case "INSUFFICIENT_BALANCE",
                 "INVALID_WITHDRAWAL_AMOUNT",
                 "VALIDATION_ERROR",
                 "UNSUPPORTED_CURRENCY",
                 "ACCOUNT_NOT_FOUND",
                 "ACCOUNT_INACTIVE" -> true;

            default -> false;
        };
    }

    private ApiException invalidResponse() {
        return new ApiException(
                200,
                "INVALID_TRANSACTION_RESPONSE",
                "The withdrawal response could not be verified.",
                Map.of()
        );
    }

    private <T> CompletableFuture<T> failed(
        String code,
        String message
    ){

        return CompletableFuture.failedFuture(
                new ApiException(
                        409,
                        code,
                        message,
                        Map.of()
                )
        );
    }

    private void clearPendingWithdrawal() {
        pendingRequest = null;
        pendingIdentity = null;
        pendingGeneration = -1;
        pendingUncertain = false;
    }

    private WithdrawalReconciliationResult
        validateReconciliationResponse(

        ApiResponse<WithdrawalReconciliationResult> response,
        BankingSession session,
        AccountDto account,
        WithdrawalRequest originalRequest

    ) {

        if (response == null
                || !response.success()
                || !"WITHDRAWAL_RECONCILED".equals(
                        response.code()
                )
                || response.data() == null) {

            throw invalidResponse();
        }

        WithdrawalReconciliationResult result =
                response.data();

        if (result.isCompleted()) {

            validateTransaction(
                    result.transaction(),
                    session,
                    account,
                    originalRequest
            );

        } else if (
                result.isNotExecuted()
                || result.isUnresolved()
        ) {

            if (result.transaction() != null) {
                throw invalidResponse();
            }

        } else {

            throw invalidResponse();
        }

        return result;
    }

    public synchronized
        CompletableFuture<WithdrawalReconciliationResult>
        reconcilePending() {

        if (processing) {

            return failed(
                    "WITHDRAWAL_IN_PROGRESS",
                    "A withdrawal operation is in progress."
            );
        }

        if (pendingRequest == null
                || pendingIdentity == null) {

            return failed(
                    "NO_PENDING_WITHDRAWAL",
                    "There is no pending withdrawal."
            );
        }

        try {

            BankingSession session =
                    sessionManager.requireSession();

            if (!pendingIdentity.matches(session)) {

                return failed(
                        "WITHDRAWAL_RECONCILIATION_UNAVAILABLE",
                        "Withdrawal reconciliation unavailable."
                );
            }

            WithdrawalRequest originalRequest =
                    pendingRequest;

            AccountDto account = requireAccount(
                    session,
                    originalRequest.accountId()
            );

            WithdrawalReconciliationRequest request =
                    new WithdrawalReconciliationRequest(

                            pendingIdentity.sessionUuid(),

                            originalRequest.accountId(),

                            originalRequest.amount(),

                            originalRequest.idempotencyKey()
                    );

            processing = true;

            CompletableFuture<WithdrawalReconciliationResult>
                    operation;

            try {

                operation = apiClient.post(

                        RECONCILIATION_ENDPOINT,

                        request,

                        session.token(),

                        new TypeReference<
                                ApiResponse<
                                        WithdrawalReconciliationResult
                                >
                        >() {}

                ).thenApply(response -> {

                    WithdrawalReconciliationResult result =
                            validateReconciliationResponse(
                                    response,
                                    session,
                                    account,
                                    originalRequest
                            );

                    sessionManager.requireCurrentSession(
                            session
                    );

                    return result;
                });

            } catch (RuntimeException exception) {

                operation = CompletableFuture.failedFuture(
                        exception
                );
            }

            return operation.whenComplete((result, error) -> {

                synchronized (this) {

                    processing = false;

                    if (error == null
                            && result != null
                            && result.isResolved()) {

                        clearPendingWithdrawal();
                    }
                }

            }).copy();

        } catch (RuntimeException exception) {

            return CompletableFuture.failedFuture(
                    exception
            );
        }
    }
}
