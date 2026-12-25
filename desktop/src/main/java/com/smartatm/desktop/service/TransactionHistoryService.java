/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.dto.TransactionDto;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionManager;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class TransactionHistoryService {

    public static final int MAX_TRANSACTIONS = 20;

    private final ApiClient apiClient;
    private final SessionManager sessionManager;

    public TransactionHistoryService(
            ApiClient apiClient,
            SessionManager sessionManager
    ) {
        this.apiClient = Objects.requireNonNull(apiClient);
        this.sessionManager = Objects.requireNonNull(sessionManager);
    }

    public CompletableFuture<List<TransactionDto>> getTransactions() {

        final BankingSession current;

        try {
            current = sessionManager.requireSession();
        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(exception);
        }

        final CompletableFuture<List<TransactionDto>> operation;

        try {
            operation = apiClient.get(
                    "transactions",
                    current.token(),
                    new TypeReference<ApiResponse<List<TransactionDto>>>() {}
            ).thenApply(response -> {

                sessionManager.requireCurrentSession(current);

                List<TransactionDto> transactions =
                        validateHistory(response, current);

                sessionManager.requireCurrentSession(current);

                return transactions;

            }).whenComplete((transactions, error) -> {

                Throwable cause = error;

                while (cause instanceof CompletionException
                        && cause.getCause() != null) {
                    cause = cause.getCause();
                }

                if (cause instanceof ApiException apiError
                        && (apiError.isUnauthorized()
                            || apiError.isForbidden()
                            || "ATM_UNAVAILABLE".equals(apiError.getCode()))) {
                    sessionManager.clearIfCurrent(current);
                }
            });

        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(exception);
        }

        // Expose an independent future without propagating
        // cancellation to the internal HTTP operation.
        CompletableFuture<List<TransactionDto>> publicFuture =
                new CompletableFuture<>();

        operation.whenComplete((transactions, error) -> {

            if (error != null) {

                publicFuture.completeExceptionally(error);

            } else {

                publicFuture.complete(transactions);
            }
        });

        return publicFuture;
    }

    private List<TransactionDto> validateHistory(
            ApiResponse<List<TransactionDto>> response,
            BankingSession current
    ) {

        if (response == null
                || !response.success()
                || !"TRANSACTIONS_RETRIEVED".equals(response.code())
                || response.data() == null
                || response.data().size() > MAX_TRANSACTIONS) {
            throw invalidResponse();
        }

        Set<String> references = new HashSet<>();
        OffsetDateTime previousDate = null;

        for (TransactionDto transaction : response.data()) {

            validateTransaction(transaction, current);

            if (!references.add(transaction.reference())
                    || (previousDate != null
                        && transaction.createdAt().isAfter(previousDate))) {
                throw invalidResponse();
            }

            // Equal timestamps are allowed: the API breaks ties by ID.
            previousDate = transaction.createdAt();
        }

        return List.copyOf(response.data());
    }

    private void validateTransaction(
            TransactionDto transaction,
            BankingSession current
    ) {

        // Only completed withdrawals and deposits are supported by the MVP.
        if (transaction == null
                || (!transaction.isWithdrawal() && !transaction.isDeposit())
                || !transaction.isCompleted()
                || transaction.reference() == null
                || transaction.reference().isBlank()
                || transaction.reference().length() > 40
                || transaction.terminalCode() == null
                || transaction.terminalCode().isBlank()
                || transaction.createdAt() == null) {
            throw invalidResponse();
        }

        AccountDto account = current.accounts().stream()
                .filter(candidate -> candidate.id() == transaction.accountId())
                .filter(candidate -> "ACTIVE".equals(candidate.status()))
                .findFirst()
                .orElseThrow(this::invalidResponse);

        if (!Objects.equals(account.currency(), transaction.currency())
                || !Objects.equals(
                        account.maskedNumber(),
                        transaction.maskedAccountNumber()
                )) {
            throw invalidResponse();
        }

        if (!validMoney(transaction.amount())
                || transaction.amount().signum() <= 0
                || !validMoney(transaction.fee())
                || !validMoney(transaction.balanceBefore())
                || !validMoney(transaction.balanceAfter())) {
            throw invalidResponse();
        }

        final BigDecimal expectedBalance;

        if (transaction.isDeposit()) {
            if (transaction.fee().compareTo(transaction.amount()) >= 0) {
                throw invalidResponse();
            }

            expectedBalance = transaction.balanceBefore()
                    .add(transaction.amount().subtract(transaction.fee()));
        } else {
            expectedBalance = transaction.balanceBefore()
                    .subtract(transaction.totalDebit());
        }

        if (expectedBalance.compareTo(transaction.balanceAfter()) != 0) {
            throw invalidResponse();
        }

        // Historical terminal codes and balances need not match the current
        // terminal or current account balance.
    }

    private static boolean validMoney(BigDecimal value) {
        return value != null
                && value.signum() >= 0
                && value.stripTrailingZeros().scale() <= 2;
    }

    private ApiException invalidResponse() {
        return new ApiException(
                200,
                "INVALID_TRANSACTION_RESPONSE",
                "The transaction history could not be verified.",
                Map.of()
        );
    }
}