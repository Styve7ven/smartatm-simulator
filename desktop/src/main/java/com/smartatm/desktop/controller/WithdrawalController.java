/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.config.WithdrawalRules;
import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.Screen;
import com.smartatm.desktop.navigation.ScreenController;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionSnapshot;
import com.smartatm.desktop.session.SessionTerminationReason;
import com.smartatm.desktop.dto.WithdrawalReconciliationResult;

import com.smartatm.desktop.cash.CashDispensingPlan;
import com.smartatm.desktop.ui.CashDispensingView;

import javafx.scene.layout.FlowPane;
import javafx.scene.layout.StackPane;

import com.smartatm.desktop.dto.TransactionDto;
import com.smartatm.desktop.exception.ApiException;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.ProgressIndicator;

import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletableFuture;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.geometry.Pos;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import javafx.scene.control.ContentDisplay;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.math.BigDecimal;
import com.smartatm.desktop.util.MoneyFormatter;

/**
 *
 * @author styve-ndabo
 */
public final class WithdrawalController
        implements ScreenController {

    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label terminalLabel;
    @FXML private Label cardLabel;
    @FXML private Label timerLabel;
    @FXML private Label warningLabel;

    @FXML private Label accountHeading;
    @FXML private Label amountHeading;
    @FXML private Label customHeading;
    @FXML private Label rulesLabel;
    @FXML private Label validationLabel;
    @FXML private Label selectedAmountLabel;

    @FXML private VBox accountsContainer;
    @FXML private GridPane presetsContainer;

    @FXML private Label selectionStepLabel;
    @FXML private Label confirmationStepLabel;
    @FXML private Label distributionStepLabel;

    @FXML private Label currencyLabel;
    @FXML private Label summaryHeading;
    @FXML private TextField amountField;

    @FXML private VBox selectionPane;
    @FXML private VBox confirmationPane;

    @FXML private Label confirmationTitle;
    @FXML private Label confirmationAmount;
    @FXML private Label confirmationAccount;
    @FXML private Label confirmationFee;
    @FXML private Label confirmationTotal;
    @FXML private Label confirmationNotice;

    @FXML private Button continueButton;
    @FXML private Button confirmButton;
    @FXML private Button editButton;
    @FXML private Button backButton;
    @FXML private Button logoutButton;

    @FXML private ProgressIndicator executionProgress;

    @FXML private VBox transactionResultPane;

    @FXML private Label transactionReferenceLabel;
    @FXML private Label transactionBalanceLabel;

    @FXML private VBox confirmationCard;
    @FXML private VBox recoveryCard;

    @FXML private Label recoveryTitle;
    @FXML private Label recoveryNotice;
    @FXML private Label recoveryReferenceLabel;

    @FXML private ProgressIndicator recoveryProgress;

    @FXML private Button recoveryButton;

    @FXML private VBox distributionCard;
    @FXML private VBox cashVisual;

    @FXML private StackPane cashStack;

    @FXML private FlowPane denominationsContainer;

    @FXML private Label distributionTitle;
    @FXML private Label distributionAmount;
    @FXML private Label distributionNoteCount;
    @FXML private Label distributionReference;
    @FXML private Label distributionNotice;

    @FXML private Button collectCashButton;

    private boolean recoveryMode;

    private CashDispensingView cashView;

    private TransactionDto confirmedWithdrawal;

    private ApplicationContext context;
    private NavigationManager navigation;

    private AccountDto selectedAccount;
    private BigDecimal selectedAmount;
    private WithdrawalRules rules;

    private boolean active;

    private enum ExecutionState {
        READY,
        PROCESSING,
        DECLINED,
        UNCERTAIN,
        SYNCING,
        SYNC_FAILED,
        COMPLETED,
        BLOCKED,
        RECOVERY_REQUIRED,
        RECONCILING,
        DISPENSING,
        CASH_READY
    }

    private ExecutionState executionState =
            ExecutionState.READY;

    private long entryGeneration = -1;

    @Override
    public void configure(
            ApplicationContext context,
            NavigationManager navigation
    ) {
        this.context = context;
        this.navigation = navigation;
    }

    @FXML
    private void initialize() {

                amountField.setTextFormatter(
                        new TextFormatter<String>(change ->
                                change.getControlNewText()
                                        .matches("[0-9]{0,7}")
                                        ? change
                                        : null
                        )
                );

                amountField.textProperty().addListener(
                        (observable, previous, current) ->
                                validateAmount()
                );

                showConfirmation(false);
                continueButton.setDisable(true);
                confirmButton.setDisable(true);

                cashView = new CashDispensingView(

                distributionCard,

                cashVisual,

                cashStack,

                denominationsContainer,

                distributionTitle,

                distributionAmount,

                distributionNoteCount,

                distributionReference,

                distributionNotice,

                collectCashButton
        );

        cashView.clear();
    }

    private void resetDistributionSteps() {

        selectionStepLabel.getStyleClass()
                .remove("wd-step-complete");

        confirmationStepLabel.getStyleClass()
                .remove("wd-step-complete");

        distributionStepLabel.getStyleClass()
                .removeAll(
                        "wd-step-active",
                        "wd-step-complete"
                );
    }

    @Override
    public void onEnter() {

        var sessionManager = context.getSessionManager();

        BankingSession session;

        synchronized (sessionManager) {

            session = sessionManager.requireSession();

            entryGeneration = sessionManager.generation();
        }

        active = true;

        executionState = ExecutionState.READY;

        confirmedWithdrawal = null;

        cashView.clear();

        resetDistributionSteps();

        showConfirmation(false);

        recoveryMode = false;

        setShown(confirmationCard, true);
        setShown(recoveryCard, false);

        configureLanguage();

        terminalLabel.setText(AppConfig.TERMINAL_ID);
        cardLabel.setText(session.card().maskedNumber());

        accountsContainer.getChildren().clear();

        var accounts = session.accounts().stream()
                .filter(a -> "ACTIVE".equals(a.status()))
                .filter(a -> "USD".equals(a.currency())
                        || "CDF".equals(a.currency()))
                .filter(a -> session.terminal()
                        .supportedCurrencies()
                        .contains(a.currency()))
                .toList();

        for (AccountDto account : accounts) {

            Button button = createAccountButton(account);

            accountsContainer.getChildren().add(button);
        }

        accounts.stream()
                .filter(AccountDto::defaultAccount)
                .findFirst()
                .or(() -> accounts.stream().findFirst())
                .ifPresent(this::selectAccount);

        if (accounts.isEmpty()) {

            validationLabel.setText(tr(
                    "Aucun compte disponible pour le retrait.",
                    "No account available for withdrawal."
            ));

            amountField.setDisable(true);
        }

        onSessionUpdate(
                context.getSessionManager().snapshot()
        );

        var withdrawalService = context.getWithdrawalService();

        if (withdrawalService.isProcessing()
                || withdrawalService.hasPendingWithdrawal()) {

            blockWithdrawal();

        } else {

            applyExecutionState();
        }
    }

    private void configureLanguage() {

        titleLabel.setText(tr(
                "Retrait d'espèces",
                "Cash withdrawal"
        ));

        subtitleLabel.setText(tr(
                "Choisissez votre compte et le montant souhaité.",
                "Choose your account and withdrawal amount."
        ));

        accountHeading.setText(tr(
                "01  Compte à débiter",
                "01  Debit account"
        ));

        amountHeading.setText(tr(
                "02  Montants rapides",
                "02  Quick amounts"
        ));

        customHeading.setText(tr(
                "Autre montant",
                "Other amount"
        ));

        amountField.setPromptText(tr(
                "Saisir un montant",
                "Enter an amount"
        ));

        continueButton.setText(tr(
                "Continuer",
                "Continue"
        ));

        backButton.setText(tr(
                "Retour au menu",
                "Back to menu"
        ));

        logoutButton.setText(tr(
                "Terminer la session",
                "End session"
        ));

        confirmationTitle.setText(tr(
                "Confirmer votre retrait",
                "Confirm your withdrawal"
        ));

        confirmButton.setText(tr(
                "Confirmer le retrait",
                "Confirm withdrawal"
        ));

        editButton.setText(tr(
                "Modifier le montant",
                "Change amount"
        ));

        confirmationNotice.setText(tr(
                "Vérifiez les informations avant de confirmer votre retrait.",
                "Review the information before confirming your withdrawal."
        ));

        selectionStepLabel.setText(
                tr("01  Sélection", "01  Selection")
        );

        confirmationStepLabel.setText(
                tr("02  Confirmation", "02  Confirmation")
        );

        distributionStepLabel.setText(
                tr("03  Distribution", "03  Cash dispensing")
        );

        summaryHeading.setText(
                tr("Montant du retrait", "Withdrawal amount")
        );

        accountHeading.setText(
                tr("Compte à débiter", "Debit account")
        );

        amountHeading.setText(
                tr("Montants rapides", "Quick amounts")
        );

        customHeading.setText(
                tr("Montant personnalisé", "Custom amount")
        );

        continueButton.setText(
                tr("Continuer  →", "Continue  →")
        );

        backButton.setText(
                tr("←  Retour au menu", "←  Back to menu")
        );
    }

    private Button createAccountButton(AccountDto account) {

        String accountType = switch (account.accountType()) {

            case "CURRENT" -> tr(
                    "Compte courant",
                    "Current account"
            );

            case "SAVINGS" -> tr(
                    "Compte épargne",
                    "Savings account"
            );

            default -> account.accountType();
        };

        Label currency = new Label(account.currency());
        currency.getStyleClass().add("wd-account-currency");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Region indicator = new Region();
        indicator.getStyleClass().add("wd-account-indicator");

        HBox header = new HBox(10, currency, spacer, indicator);
        header.setAlignment(Pos.CENTER_LEFT);

        Label accountNumber = new Label(
                accountType + "  •  " + account.maskedNumber()
        );

        accountNumber.getStyleClass().add("wd-account-number");
        accountNumber.setWrapText(true);

        Label balanceHeading = new Label(
                tr("Solde disponible", "Available balance")
        );

        balanceHeading.getStyleClass().add("wd-account-caption");

        Label balance = new Label(
                format(account.balance(), account.currency())
        );

        balance.getStyleClass().add("wd-account-balance");
        balance.setWrapText(true);

        VBox content = new VBox(
                5,
                header,
                accountNumber,
                balanceHeading,
                balance
        );

        content.setAlignment(Pos.CENTER_LEFT);

        content.setMinWidth(0);
        content.setMaxWidth(Double.MAX_VALUE);
        content.setMaxHeight(Region.USE_PREF_SIZE);

        Button button = new Button();

        button.setGraphic(content);
        button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);

        button.setMinWidth(0);
        button.setMaxWidth(Double.MAX_VALUE);

        // Prevent excessive vertical expansion
        button.setMinHeight(144);
        button.setPrefHeight(144);
        button.setMaxHeight(144);

        VBox.setVgrow(button, Priority.NEVER);

        // Adapt the graphic to the available card width
        content.prefWidthProperty().bind(
                button.widthProperty()
                        .subtract(36)
                        .map(width -> Math.max(0, width.doubleValue()))
        );

        button.getStyleClass().add("wd-account");
        button.setUserData(account.id());

        button.setAccessibleText(
                account.currency() + " "
                + accountType + " "
                + account.maskedNumber()
        );

        button.setOnAction(event -> selectAccount(account));

        return button;
    }

    private void selectAccount(AccountDto account) {
        if (executionState != ExecutionState.READY) {
            return;
        }

        selectedAccount = account;

        rules = WithdrawalRules.forCurrency(
                account.currency()
        );

        selectedAmount = null;

        for (var node : accountsContainer.getChildren()) {

            node.getStyleClass().remove("wd-selected");

            if (Long.valueOf(account.id())
                    .equals(node.getUserData())) {

                node.getStyleClass().add("wd-selected");
            }
        }

        presetsContainer.getChildren().clear();

        currencyLabel.setText(account.currency());

        int index = 0;

        for (BigDecimal amount : rules.presets()) {

            Button button = new Button(
                    format(amount, account.currency())
            );

            button.getStyleClass().add("wd-preset");

            button.setMaxWidth(Double.MAX_VALUE);
            button.setMaxHeight(Double.MAX_VALUE);

            button.setUserData(amount);

            button.setOnAction(event ->
                    amountField.setText(
                            amount.stripTrailingZeros().toPlainString()
                    )
            );

            GridPane.setHgrow(button, Priority.ALWAYS);

            presetsContainer.add(
                    button,
                    index % 3,
                    index / 3
            );

            index++;
        }

        rulesLabel.setText(
                tr("Minimum : ", "Minimum: ")
                + format(rules.minimum(), account.currency())
                + tr("  |  Maximum : ", "  |  Maximum: ")
                + format(rules.maximum(), account.currency())
                + tr("  |  Multiple : ", "  |  Multiple: ")
                + format(rules.multiple(), account.currency())
        );

        amountField.setDisable(false);
        amountField.clear();

        validateAmount();
    }

    private void validateAmount() {
        if (executionState != ExecutionState.READY) {
            return;
        }

        selectedAmount = null;

        continueButton.setDisable(true);

        selectedAmountLabel.setText(
                selectedAccount == null
                ? "..."
                : format(BigDecimal.ZERO, selectedAccount.currency())
        );

        validationLabel.getStyleClass()
                .removeAll("wd-error", "wd-success");

        for (var node : presetsContainer.getChildren()) {
            node.getStyleClass().remove("wd-selected");
        }

        if (selectedAccount == null || rules == null) {
            return;
        }

        String input = amountField.getText();

        if (input == null || input.isBlank()) {

            validationLabel.setText(tr(
                    "Sélectionnez ou saisissez un montant.",
                    "Select or enter an amount."
            ));

            return;
        }

        BigDecimal amount;

        try {

            amount = new BigDecimal(input);

        } catch (NumberFormatException exception) {

            showInvalidAmount();
            return;
        }

        if (!rules.isValidAmount(amount)) {

            showInvalidAmount();
            return;
        }

        selectedAmount = amount;

        selectedAmountLabel.setText(
                format(amount, selectedAccount.currency())
        );

        validationLabel.setText(tr(
                "Montant valide.",
                "Valid amount."
        ));

        validationLabel.getStyleClass().add("wd-success");

        for (var node : presetsContainer.getChildren()) {

            if (node.getUserData() instanceof BigDecimal preset
                    && preset.compareTo(amount) == 0) {

                node.getStyleClass().add("wd-selected");
            }
        }

        continueButton.setDisable(!active);
    }

    private void showInvalidAmount() {

        validationLabel.setText(tr(
                "Montant non autorisé. Vérifiez les limites et les multiples.",
                "Invalid amount. Check the limits and denominations."
        ));

        validationLabel.getStyleClass().add("wd-error");
    }

    @FXML
    private void handleContinue() {

        if (!isCurrentView(entryGeneration)
                || executionState != ExecutionState.READY
                || selectedAccount == null
                || selectedAmount == null
                || rules == null
                || !rules.isValidAmount(selectedAmount)) {

            return;
        }

        var withdrawalService = context.getWithdrawalService();

        if (withdrawalService.isProcessing()
                || withdrawalService.hasPendingWithdrawal()) {

            blockWithdrawal();
            return;
        }

        String currency = selectedAccount.currency();

        confirmationAmount.setText(
                format(selectedAmount, currency)
        );

        confirmationAccount.setText(
                tr("Compte : ", "Account: ")
                + selectedAccount.maskedNumber()
                + "  " + currency
        );

        confirmationFee.setText(
                tr("Frais : ", "Fee: ")
                + format(rules.fee(), currency)
        );

        confirmationTotal.setText(
                tr("Total à débiter : ", "Total debit: ")
                + format(
                        rules.totalDebit(selectedAmount),
                        currency
                )
        );

        confirmationTitle.setText(tr(
                "Confirmer votre retrait",
                "Confirm your withdrawal"
        ));

        setExecutionNotice(
                "Vérifiez les informations avant de confirmer.",
                "Review the information before confirming.",
                "wd-muted"
        );

        showConfirmation(true);

        applyExecutionState();
    }

    @FXML
    private void handleEdit() {

        if (!isCurrentView(entryGeneration)
                || (executionState != ExecutionState.READY
                && executionState != ExecutionState.DECLINED)) {

            return;
        }

        executionState = ExecutionState.READY;

        showConfirmation(false);

        validateAmount();

        applyExecutionState();
    }

    @FXML
    private void handleCollectCash() {

        if (!isCurrentView(entryGeneration)
                || executionState != ExecutionState.CASH_READY) {

            return;
        }

        executionState = ExecutionState.COMPLETED;

        cashView.showCollected();

        confirmedWithdrawal = null;

        distributionStepLabel.getStyleClass()
                .remove("wd-step-active");

        distributionStepLabel.getStyleClass()
                .add("wd-step-complete");

        subtitleLabel.setText(tr(
                "Votre opération est terminée.",
                "Your transaction is complete."
        ));

        backButton.setText(tr(
                "←  Nouvelle opération",
                "←  New transaction"
        ));

        applyExecutionState();
    }

    @FXML
    private void handleConfirm() {

        long generation = entryGeneration;

        if (!isCurrentView(generation)
                || !confirmationPane.isVisible()) {

            return;
        }

        /*
         * Le retrait est déjà confirmé.
         * Seule l'actualisation du solde est autorisée.
         */

        if (executionState == ExecutionState.SYNC_FAILED) {

            refreshBalances(generation);
            return;
        }

        boolean retry =
                executionState == ExecutionState.UNCERTAIN;

        if (!retry && executionState != ExecutionState.READY) {
            return;
        }

        var service = context.getWithdrawalService();

        if (service.isProcessing()) {
            blockWithdrawal();
            return;
        }

        if (retry) {

            if (!service.hasPendingWithdrawal()) {

                blockWithdrawal();
                return;
            }

        } else {

            if (service.hasPendingWithdrawal()) {

                blockWithdrawal();
                return;
            }

            if (selectedAccount == null
                    || selectedAmount == null
                    || rules == null
                    || !rules.isValidAmount(selectedAmount)) {

                return;
            }
        }

        executionState = ExecutionState.PROCESSING;

        setExecutionNotice(
                "Veuillez patienter. Vérification bancaire en cours.",
                "Please wait. Bank verification in progress.",
                "wd-muted"
        );

        applyExecutionState();

        CompletableFuture<TransactionDto> operation;

        try {

            operation = retry

                    ? service.retryPending()

                    : service.withdraw(
                            selectedAccount.id(),
                            selectedAmount
                    );

        } catch (RuntimeException exception) {

            operation = CompletableFuture.failedFuture(
                    exception
            );
        }

        operation.whenComplete((transaction, error) ->

                Platform.runLater(() ->

                        finishWithdrawal(
                                generation,
                                transaction,
                                error
                        )
                )
        );
    }

    private boolean isCurrentView(long generation) {

        if (!active
                || entryGeneration != generation
                || navigation.isSessionEnding()
                || context.getApplicationShutdownManager()
                        .isShuttingDown()) {

            return false;
        }

        SessionSnapshot snapshot = context
                .getSessionManager()
                .snapshot();

        return snapshot.authenticated()
                && snapshot.generation() == generation;
    }

    private void setShown(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private void setExecutionNotice(
        String french,
        String english,
        String style
    ) {

        confirmationNotice.getStyleClass().removeAll(
                "wd-muted",
                "wd-warning",
                "wd-error",
                "wd-success"
        );

        confirmationNotice.getStyleClass().add(style);

        confirmationNotice.setText(
                tr(french, english)
        );
    }

    private void applyExecutionState() {
        boolean ready =
                executionState == ExecutionState.READY;

        boolean declined =
                executionState == ExecutionState.DECLINED;

        boolean uncertain =
                executionState == ExecutionState.UNCERTAIN;

        boolean syncFailed =
                executionState == ExecutionState.SYNC_FAILED;

        boolean completed =
                executionState == ExecutionState.COMPLETED;

        boolean busy =
            executionState == ExecutionState.PROCESSING
            || executionState == ExecutionState.SYNCING
            || executionState == ExecutionState.RECONCILING
            || executionState == ExecutionState.DISPENSING;


        accountsContainer.setDisable(!ready);
        presetsContainer.setDisable(!ready);

        amountField.setDisable(
                !ready || selectedAccount == null
        );

        continueButton.setDisable(
                !active || !ready || selectedAmount == null
        );

        boolean showConfirm =
                ready || uncertain || syncFailed || busy;

        setShown(confirmButton, showConfirm);

        confirmButton.setDisable(
                !ready && !uncertain && !syncFailed
        );

        confirmButton.setText(
                switch (executionState) {

                    case PROCESSING -> tr(
                            "Traitement en cours...",
                            "Processing..."
                    );

                    case UNCERTAIN -> tr(
                            "Vérifier le retrait",
                            "Check withdrawal"
                    );

                    case SYNCING -> tr(
                            "Actualisation du solde...",
                            "Updating balance..."
                    );

                    case SYNC_FAILED -> tr(
                            "Actualiser le solde",
                            "Refresh balance"
                    );

                    default -> tr(
                            "Confirmer le retrait",
                            "Confirm withdrawal"
                    );
                }
        );

        setShown(editButton, ready || declined);

        editButton.setDisable(!ready && !declined);

        setShown(executionProgress, busy);

        backButton.setDisable(
                !ready && !declined && !completed
        );

        logoutButton.setDisable(
                busy
                || executionState == ExecutionState.CASH_READY
        );

        if (recoveryMode) {

            boolean canReconcile =
                    executionState
                    == ExecutionState.RECOVERY_REQUIRED;

            boolean canRefresh =
                    executionState
                    == ExecutionState.SYNC_FAILED;

            setShown(
                    recoveryButton,
                    canReconcile || canRefresh || busy
            );

            recoveryButton.setDisable(
                    !canReconcile && !canRefresh
            );

            setShown(recoveryProgress, busy);

            recoveryButton.setText(

                    switch (executionState) {

                        case RECONCILING -> tr(
                                "Vérification bancaire...",
                                "Bank verification..."
                        );

                        case SYNCING -> tr(
                                "Actualisation des soldes...",
                                "Updating balances..."
                        );

                        case SYNC_FAILED -> tr(
                                "Actualiser les soldes",
                                "Refresh balances"
                        );

                        default -> tr(
                                "Vérifier l'opération précédente",
                                "Check previous transaction"
                        );
                    }
            );
        }
    }

    private void finishWithdrawal(
        long generation,
        TransactionDto transaction,
        Throwable error
    ) {

        if (!isCurrentView(generation)) {
            return;
        }

        if (executionState != ExecutionState.PROCESSING) {
            return;
        }

        if (error != null) {

            handleWithdrawalFailure(error);
            return;
        }

        showSuccessfulWithdrawal(transaction);

        refreshBalances(generation);
    }

    private void showSuccessfulWithdrawal(
        TransactionDto transaction
    ) {

        confirmedWithdrawal = transaction;

        String currency = transaction.currency();

        confirmationTitle.setText(tr(
                "Retrait confirmé",
                "Withdrawal confirmed"
        ));

        subtitleLabel.setText(tr(
                "Votre opération bancaire a été enregistrée.",
                "Your banking transaction has been recorded."
        ));

        confirmationAmount.setText(
                format(transaction.amount(), currency)
        );

        confirmationAccount.setText(
                tr("Compte : ", "Account: ")
                + transaction.maskedAccountNumber()
                + "  " + currency
        );

        confirmationFee.setText(
                tr("Frais : ", "Fee: ")
                + format(transaction.fee(), currency)
        );

        confirmationTotal.setText(
                tr("Total débité : ", "Total debited: ")
                + format(transaction.totalDebit(), currency)
        );

        transactionReferenceLabel.setText(
                tr("Référence : ", "Reference: ")
                + transaction.reference()
        );

        transactionBalanceLabel.setText(
                tr(
                        "Solde après ce retrait : ",
                        "Balance after this withdrawal: "
                )
                + format(transaction.balanceAfter(), currency)
        );

        setShown(transactionResultPane, true);
    }

    private void handleWithdrawalFailure(Throwable error) {

        Throwable cause = error;

        while (cause instanceof CompletionException
                && cause.getCause() != null) {

            cause = cause.getCause();
        }

        ApiException apiError =
                cause instanceof ApiException exception
                ? exception
                : null;

        String code =
                apiError != null && apiError.getCode() != null
                ? apiError.getCode()
                : "";

        /*
         * Une session refusée ne doit plus permettre
         * d'afficher ou de manipuler des données bancaires.
         */

        if (apiError != null
                && (apiError.isUnauthorized()
                || apiError.isForbidden()
                || "ATM_UNAVAILABLE".equals(code))) {

            navigation.terminateSession(
                    SessionTerminationReason.SECURITY_ERROR
            );

            return;
        }

        if ("WITHDRAWAL_RECONCILIATION_REQUIRED".equals(code)
                || "WITHDRAWAL_PENDING".equals(code)
                || "WITHDRAWAL_IN_PROGRESS".equals(code)
                || "NO_PENDING_WITHDRAWAL".equals(code)) {

            blockWithdrawal();
            return;
        }

        /*
         * Le backend a éventuellement débité le compte,
         * mais nous ne disposons pas d'une confirmation.
         */

        if (context.getWithdrawalService()
                .hasPendingWithdrawal()) {

            executionState = ExecutionState.UNCERTAIN;

            setExecutionNotice(
                    "Le résultat du retrait n'est pas confirmé. "
                    + "Vérifiez cette opération avant de continuer.",

                    "The withdrawal result is unconfirmed. "
                    + "Check this transaction before continuing.",

                    "wd-warning"
            );

            applyExecutionState();

            return;
        }

        executionState = ExecutionState.DECLINED;

        switch (code) {

            case "INSUFFICIENT_BALANCE" ->

                    setExecutionNotice(
                            "Solde insuffisant pour effectuer ce retrait.",
                            "Insufficient balance for this withdrawal.",
                            "wd-error"
                    );

            case "INVALID_WITHDRAWAL_AMOUNT",
                 "VALIDATION_ERROR" ->

                    setExecutionNotice(
                            "Le montant du retrait n'est pas autorisé.",
                            "The withdrawal amount is not permitted.",
                            "wd-error"
                    );

            case "ACCOUNT_NOT_FOUND",
                 "ACCOUNT_INACTIVE" ->

                    setExecutionNotice(
                            "Ce compte n'est pas disponible.",
                            "This account is unavailable.",
                            "wd-error"
                    );

            case "UNSUPPORTED_CURRENCY" ->

                    setExecutionNotice(
                            "Cette devise n'est pas disponible.",
                            "This currency is unavailable.",
                            "wd-error"
                    );

            default ->

                    setExecutionNotice(
                            "Impossible de traiter la demande de retrait.",
                            "Unable to process the withdrawal request.",
                            "wd-error"
                    );
        }

        applyExecutionState();
    }

    private void blockWithdrawal() {

        recoveryMode = true;

        showConfirmation(true);

        setShown(confirmationCard, false);
        setShown(recoveryCard, true);

        recoveryReferenceLabel.setText("");

        setShown(recoveryReferenceLabel, false);

        boolean canReconcile = context
                .getWithdrawalService()
                .canReconcilePending();

        if (canReconcile) {

            executionState =
                    ExecutionState.RECOVERY_REQUIRED;

            recoveryTitle.setText(tr(
                    "Opération à vérifier",
                    "Transaction requiring verification"
            ));

            recoveryNotice.setText(tr(
                    "Une opération précédente nécessite "
                    + "une vérification bancaire. "
                    + "Aucun nouveau débit ne sera effectué.",

                    "A previous transaction requires "
                    + "bank verification. "
                    + "No new debit will be performed."
            ));

        } else {

            executionState = ExecutionState.BLOCKED;

            recoveryTitle.setText(tr(
                    "Retrait indisponible",
                    "Withdrawal unavailable"
            ));

            recoveryNotice.setText(tr(
                    "Les retraits sont temporairement "
                    + "indisponibles. Terminez votre session.",

                    "Withdrawals are temporarily "
                    + "unavailable. End your session."
            ));
        }

        subtitleLabel.setText(tr(
                "Vérification bancaire sécurisée.",
                "Secure banking verification."
        ));

        applyExecutionState();
    }

    private void refreshBalances(long generation) {

        if (!isCurrentView(generation)) {
            return;
        }

        executionState = ExecutionState.SYNCING;

        setExecutionNotice(
                "Retrait confirmé. Actualisation de vos soldes...",
                "Withdrawal confirmed. Updating your balances...",
                "wd-success"
        );

        applyExecutionState();

        try {

            context.getAuthenticationService()
                    .me()
                    .whenComplete((session, error) ->

                            Platform.runLater(() ->

                                    finishBalanceRefresh(
                                            generation,
                                            error
                                    )
                            )
                    );

        } catch (RuntimeException exception) {

            finishBalanceRefresh(
                    generation,
                    exception
            );
        }
    }

    private void beginCashDistribution(long generation) {

        if (!isCurrentView(generation)
                || recoveryMode
                || executionState != ExecutionState.SYNCING) {

            return;
        }

        try {

            if (confirmedWithdrawal == null) {

                throw new IllegalStateException(
                        "Missing confirmed withdrawal."
                );
            }

            CashDispensingPlan plan =
                    CashDispensingPlan.create(

                            confirmedWithdrawal.currency(),

                            confirmedWithdrawal.amount()
                    );

            cashView.prepare(

                    plan,

                    confirmedWithdrawal.reference(),

                    context.getLanguageManager().isFrench(),

                    this::format
            );

            showConfirmation(true);

            setShown(confirmationCard, false);

            setShown(recoveryCard, false);

            resetDistributionSteps();

            selectionStepLabel.getStyleClass()
                    .remove("wd-step-active");

            confirmationStepLabel.getStyleClass()
                    .remove("wd-step-active");

            selectionStepLabel.getStyleClass()
                    .add("wd-step-complete");

            confirmationStepLabel.getStyleClass()
                    .add("wd-step-complete");

            distributionStepLabel.getStyleClass()
                    .add("wd-step-active");

            subtitleLabel.setText(tr(
                    "Distribution virtuelle des espèces.",
                    "Virtual cash dispensing."
            ));

            executionState = ExecutionState.DISPENSING;

            applyExecutionState();

            cashView.animate(() -> {

                if (!isCurrentView(generation)
                        || executionState
                            != ExecutionState.DISPENSING) {

                    return;
                }

                executionState = ExecutionState.CASH_READY;

                cashView.showReady();

                applyExecutionState();
            });

        } catch (RuntimeException exception) {

            /*
             * A visual failure must never be interpreted
             * as a failed banking transaction.
             */

            cashView.clear();

            setShown(confirmationCard, true);

            setShown(recoveryCard, false);

            resetDistributionSteps();

            showConfirmation(true);

            executionState = ExecutionState.COMPLETED;

            setExecutionNotice(
                    "Retrait enregistré. Vos soldes sont "
                    + "à jour. Simulation de distribution "
                    + "indisponible.",

                    "Withdrawal recorded. Your balances "
                    + "are up to date. Cash dispensing "
                    + "simulation unavailable.",

                    "wd-warning"
            );

            applyExecutionState();
        }
    }

    private void finishBalanceRefresh(
        long generation,
        Throwable error
    ) {

        if (!isCurrentView(generation)
                || recoveryMode
                || executionState != ExecutionState.SYNCING) {

            return;
        }

        if (error != null) {

            executionState = ExecutionState.SYNC_FAILED;

            setExecutionNotice(
                    "Le retrait a réussi, mais le solde "
                    + "n'a pas pu être actualisé. "
                    + "Réessayez l'actualisation ou "
                    + "terminez votre session.",

                    "The withdrawal succeeded, but your "
                    + "balance could not be refreshed. "
                    + "Retry the refresh or end your session.",

                    "wd-warning"
            );

            applyExecutionState();

            return;
        }

        beginCashDistribution(generation);
    }

    private void showConfirmation(boolean visible) {

        selectionPane.setVisible(!visible);
        selectionPane.setManaged(!visible);

        confirmationPane.setVisible(visible);
        confirmationPane.setManaged(visible);

        selectionStepLabel.getStyleClass()
                .remove("wd-step-active");

        confirmationStepLabel.getStyleClass()
                .remove("wd-step-active");

        if (visible) {

            confirmationStepLabel.getStyleClass()
                    .add("wd-step-active");

        } else {

            selectionStepLabel.getStyleClass()
                    .add("wd-step-active");
        }

        if (context != null) {

            subtitleLabel.setText(
                    visible
                    ? tr(
                            "Vérifiez les détails de votre retrait.",
                            "Review your withdrawal details."
                    )
                    : tr(
                            "Choisissez votre compte et le montant souhaité.",
                            "Choose your account and withdrawal amount."
                    )
            );
        }
    }

    @FXML
    private void handleRecovery() {

        long generation = entryGeneration;

        if (!recoveryMode
                || !isCurrentView(generation)) {

            return;
        }

        if (executionState == ExecutionState.SYNC_FAILED) {

            refreshRecoveredBalances(generation);
            return;
        }

        if (executionState
                != ExecutionState.RECOVERY_REQUIRED) {

            return;
        }

        executionState = ExecutionState.RECONCILING;

        recoveryNotice.setText(tr(
                "Veuillez patienter. Vérification "
                + "de l'opération précédente...",

                "Please wait. Checking "
                + "the previous transaction..."
        ));

        applyExecutionState();

        context.getWithdrawalService()
                .reconcilePending()

                .whenComplete((result, error) ->

                        Platform.runLater(() ->

                                finishReconciliation(
                                        generation,
                                        result,
                                        error
                                )
                        )
                );
    }

    @FXML
    private void handleBack() {

        if (!isCurrentView(entryGeneration)
                || backButton.isDisabled()) {

            return;
        }

        try {

            navigation.navigateTo(Screen.DASHBOARD);

        } catch (IOException | RuntimeException exception) {

            navigation.terminateSession(
                    SessionTerminationReason.SECURITY_ERROR
            );
        }
    }

    @FXML
    private void handleLogout() {

        if (active && !logoutButton.isDisabled()) {

            navigation.terminateSession(
                    SessionTerminationReason.USER_LOGOUT
            );
        }
    }

   @Override
    public void onSessionUpdate(SessionSnapshot snapshot) {
        if (!active
                || !snapshot.authenticated()
                || snapshot.generation() != entryGeneration) {

            return;
        }

        long seconds = Math.max(
                0,
                Math.min(
                        snapshot.remainingSeconds(),
                        snapshot.idleRemainingSeconds()
                )
        );

        boolean warning = context.getSessionMonitor()
                .isWarning(snapshot);

        timerLabel.setText(
                String.format(
                        "%02d:%02d",
                        seconds / 60,
                        seconds % 60
                )
        );

        warningLabel.setText(
                warning
                        ? tr(
                                "Votre session expire bientôt.",
                                "Your session will expire soon."
                        )
                        : ""
        );

        warningLabel.setVisible(warning);
        warningLabel.setManaged(warning);

        timerLabel.getStyleClass().remove("wd-timer-warning");

        if (warning) {
            timerLabel.getStyleClass().add("wd-timer-warning");
        }
    }

    @Override
    public void onExit() {

        active = false;
        entryGeneration = -1;

        selectedAccount = null;
        selectedAmount = null;
        rules = null;

        amountField.clear();

        accountsContainer.getChildren().clear();
        presetsContainer.getChildren().clear();

        cardLabel.setText("");
        confirmationAccount.setText("");
        confirmationAmount.setText("");
        confirmationFee.setText("");
        confirmationTotal.setText("");
        transactionReferenceLabel.setText("");
        transactionBalanceLabel.setText("");

        confirmationNotice.setText("");

        selectedAmountLabel.setText("...");
        validationLabel.setText("");
        currencyLabel.setText("");
        rulesLabel.setText("");

        timerLabel.setText("");
        warningLabel.setText("");

        recoveryMode = false;

        recoveryTitle.setText("");
        recoveryNotice.setText("");
        recoveryReferenceLabel.setText("");
        setShown(transactionResultPane, false);
        setShown(executionProgress, false);
        setShown(recoveryReferenceLabel, false);
        setShown(recoveryProgress, false);

        confirmedWithdrawal = null;

        if (cashView != null) {
            cashView.clear();
        }

    }

    private String format(
        BigDecimal amount,
        String currency
    ) {

        return MoneyFormatter.format(
                amount,
                currency,
                context.getLanguageManager().isFrench()
        );
    }

    private String tr(String fr, String en) {

        return context.getLanguageManager()
                .translate(fr, en);
    }

    private void finishReconciliation(

        long generation,

        WithdrawalReconciliationResult result,

        Throwable error

    ) {

        if (!isCurrentView(generation)
                || !recoveryMode
                || executionState
                    != ExecutionState.RECONCILING) {

            return;
        }

        if (error != null) {

            Throwable cause = error;

            while (cause instanceof CompletionException
                    && cause.getCause() != null) {

                cause = cause.getCause();
            }

            if (cause instanceof ApiException apiError

                    && (apiError.isUnauthorized()
                    || apiError.isForbidden()
                    || "ATM_UNAVAILABLE".equals(
                            apiError.getCode()
                    ))) {

                navigation.terminateSession(
                        SessionTerminationReason.SECURITY_ERROR
                );

                return;
            }

            if (!context.getWithdrawalService()
                    .canReconcilePending()) {

                blockWithdrawal();
                return;
            }

            executionState =
                    ExecutionState.RECOVERY_REQUIRED;

            recoveryNotice.setText(tr(
                    "La vérification a échoué. "
                    + "Réessayez lorsque la connexion "
                    + "est disponible.",

                    "Verification failed. "
                    + "Try again when the connection "
                    + "is available."
            ));

            applyExecutionState();

            return;
        }

        if (result == null) {

            blockWithdrawal();
            return;
        }

        if (result.isUnresolved()) {

            executionState =
                    ExecutionState.RECOVERY_REQUIRED;

            recoveryNotice.setText(tr(
                    "Le résultat bancaire reste incertain. "
                    + "Réessayez ultérieurement.",

                    "The banking result remains unconfirmed. "
                    + "Please try again later."
            ));

            applyExecutionState();

            return;
        }

        if (result.isCompleted()) {

            TransactionDto transaction =
                    result.transaction();

            recoveryTitle.setText(tr(
                    "Retrait précédent confirmé",
                    "Previous withdrawal confirmed"
            ));

            recoveryReferenceLabel.setText(

                    tr("Montant : ", "Amount: ")

                    + format(
                            transaction.amount(),
                            transaction.currency()
                    )

                    + "\n"

                    + tr("Référence : ", "Reference: ")

                    + transaction.reference()
            );

            setShown(recoveryReferenceLabel, true);

        } else if (result.isNotExecuted()) {

            recoveryTitle.setText(tr(
                    "Retrait précédent non exécuté",
                    "Previous withdrawal not executed"
            ));

            recoveryReferenceLabel.setText(tr(
                    "Aucun débit enregistré pour cette opération.",
                    "No debit was recorded for this transaction."
            ));

            setShown(recoveryReferenceLabel, true);

        } else {

            blockWithdrawal();
            return;
        }

        refreshRecoveredBalances(generation);
    }

    private void refreshRecoveredBalances(long generation) {

        if (!isCurrentView(generation)
                || !recoveryMode) {

            return;
        }

        executionState = ExecutionState.SYNCING;

        recoveryNotice.setText(tr(
                "Vérification terminée. "
                + "Actualisation de vos soldes...",

                "Verification completed. "
                + "Updating your balances..."
        ));

        applyExecutionState();

        try {

            context.getAuthenticationService()
                    .me()

                    .whenComplete((session, error) ->

                            Platform.runLater(() ->

                                    finishRecoveryRefresh(
                                            generation,
                                            error
                                    )
                            )
                    );

        } catch (RuntimeException exception) {

            finishRecoveryRefresh(
                    generation,
                    exception
            );
        }
    }

    private void finishRecoveryRefresh(
        long generation,
        Throwable error
    ) {

        if (!isCurrentView(generation)
                || !recoveryMode
                || executionState != ExecutionState.SYNCING) {

            return;
        }

        if (error != null) {

            executionState = ExecutionState.SYNC_FAILED;

            recoveryNotice.setText(tr(
                    "Le résultat bancaire est connu, mais "
                    + "les soldes n'ont pas pu être actualisés.",

                    "The banking result is known, but "
                    + "balances could not be refreshed."
            ));

        } else {

            executionState = ExecutionState.COMPLETED;

            recoveryNotice.setText(tr(
                    "Vérification terminée. Vos soldes sont "
                    + "à jour. Vous pouvez retourner au menu.",

                    "Verification completed. Your balances "
                    + "are up to date. You can return to the menu."
            ));
        }

        applyExecutionState();
    }
}
