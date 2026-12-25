/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.cash.CashDepositPlan;
import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.dto.DepositReconciliationResult;
import com.smartatm.desktop.dto.TransactionDto;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.Screen;
import com.smartatm.desktop.navigation.ScreenController;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionSnapshot;
import com.smartatm.desktop.session.SessionTerminationReason;
import com.smartatm.desktop.util.MoneyFormatter;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class DepositController implements ScreenController {

    @FXML private BorderPane root;
    @FXML private Label cardLabel;
    @FXML private Label terminalLabel;
    @FXML private Label timerLabel;
    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label warningLabel;
    @FXML private Label selectionStep;
    @FXML private Label confirmationStep;
    @FXML private Label resultStep;

    @FXML private VBox selectionPane;
    @FXML private FlowPane selectionColumns;
    @FXML private VBox accountColumn;
    @FXML private VBox cashColumn;
    @FXML private VBox accountsContainer;
    @FXML private FlowPane noteCards;
    @FXML private Label accountHeading;
    @FXML private Label cashHeading;
    @FXML private Label cashHint;
    @FXML private VBox banknoteVisual;
    @FXML private Label banknoteCount;
    @FXML private Label noteCountLabel;
    @FXML private Label rulesLabel;
    @FXML private Label summaryHeading;
    @FXML private Label amountLabel;
    @FXML private Button resetButton;
    @FXML private Button continueButton;

    @FXML private VBox confirmationPane;
    @FXML private Label confirmationTitle;
    @FXML private Label confirmationAmount;
    @FXML private Label confirmationAccount;
    @FXML private Label confirmationNotes;
    @FXML private Label confirmationFee;
    @FXML private Label confirmationNet;
    @FXML private Label confirmationNotice;
    @FXML private Button confirmButton;
    @FXML private Button editButton;
    @FXML private ProgressIndicator confirmationProgress;

    @FXML private VBox statusPane;
    @FXML private Label statusTitle;
    @FXML private Label statusAmount;
    @FXML private Label statusDetails;
    @FXML private Label statusNotice;
    @FXML private ProgressIndicator statusProgress;
    @FXML private Button statusAction;

    @FXML private HBox footerSecurity;
    @FXML private Label securityLabel;
    @FXML private Button backButton;
    @FXML private Button logoutButton;

    private enum State {
        SELECT, CONFIRM, SENDING, WAITING, RECOVERY, RECONCILING,
        BLOCKED, REFRESHING, REFRESH_FAILED, DONE
    }

    private record NoteControls(VBox card, Label quantity, Button remove, Button add) { }

    private ApplicationContext context;
    private NavigationManager navigation;
    private boolean active;
    private long entryGeneration = -1;
    private State state = State.SELECT;
    private AccountDto selectedAccount;
    private CashDepositPlan plan;
    private boolean startedHere;
    private final Map<Long, Button> accountButtons = new LinkedHashMap<>();
    private final Map<Long, NoteControls> controls = new LinkedHashMap<>();

    @Override
    public void configure(ApplicationContext context, NavigationManager navigation) {
        this.context = context;
        this.navigation = navigation;
    }

    @FXML
    private void initialize() {
        selectionColumns.widthProperty().addListener((o, oldWidth, newWidth) ->
                resizeColumns(newWidth.doubleValue()));
        noteCards.widthProperty().addListener((o, oldWidth, newWidth) ->
                resizeNotes(newWidth.doubleValue()));
        root.widthProperty().addListener((o, oldWidth, newWidth) ->
                shown(footerSecurity, newWidth.doubleValue() >= 760));
        shown(confirmationPane, false);
        shown(statusPane, false);
        shown(confirmationProgress, false);
        shown(statusProgress, false);
    }

    @Override
    public void onEnter() {
        var manager = context.getSessionManager();
        BankingSession session;
        synchronized (manager) {
            session = manager.requireSession();
            entryGeneration = manager.generation();
        }
        active = true;
        startedHere = false;
        clearDraft();

        titleLabel.setText(tr("Dépôt d'espèces", "Cash deposit"));
        cardLabel.setText(session.card().maskedNumber());
        terminalLabel.setText(session.terminal().code());
        accountHeading.setText(tr("Compte à créditer", "Account to credit"));
        cashHeading.setText(tr("Insertion virtuelle des billets", "Insert virtual banknotes"));
        cashHint.setText(tr("Ajoutez ou retirez des billets avant la confirmation.",
                "Add or remove notes before confirming."));
        summaryHeading.setText(tr("Montant total inséré", "Total inserted"));
        resetButton.setText(tr("Réinitialiser", "Reset"));
        continueButton.setText(tr("Continuer  →", "Continue  →"));
        confirmationTitle.setText(tr("Confirmer votre dépôt", "Confirm your deposit"));
        confirmButton.setText(tr("Confirmer le dépôt", "Confirm deposit"));
        editButton.setText(tr("Modifier", "Edit"));
        logoutButton.setText(tr("Terminer la session", "End session"));
        securityLabel.setText(tr("Session bancaire sécurisée", "Secure banking experience"));
        selectionStep.setText(tr("01  Insertion", "01  Insert notes"));
        confirmationStep.setText(tr("02  Confirmation", "02  Confirmation"));
        resultStep.setText(tr("03  Résultat", "03  Result"));

        if (context.getDepositService().hasPendingDeposit()
                || context.getDepositService().isProcessing()) {
            showRecovery();
        } else {
            showSelection(session);
        }
        onSessionUpdate(manager.snapshot());
    }

    private void showSelection(BankingSession session) {
        clearDraft();
        var accounts = session.accounts().stream()
                .filter(a -> "ACTIVE".equals(a.status()))
                .filter(a -> "USD".equals(a.currency()) || "CDF".equals(a.currency()))
                .filter(a -> session.terminal().supportedCurrencies().contains(a.currency()))
                .toList();

        for (AccountDto account : accounts) {
            Button button = createAccountButton(account);
            accountButtons.put(account.id(), button);
            accountsContainer.getChildren().add(button);
        }

        setState(State.SELECT);
        accounts.stream().filter(AccountDto::defaultAccount).findFirst()
                .or(() -> accounts.stream().findFirst())
                .ifPresent(this::selectAccount);

        if (selectedAccount == null) {
            rulesLabel.setText(tr("Aucun compte disponible pour le dépôt.",
                    "No account available for deposits."));
            updateDraft();
        }
    }

    private Button createAccountButton(AccountDto account) {
        Label currency = label(account.currency(), "wd-account-currency");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        Region indicator = new Region();
        indicator.getStyleClass().add("wd-account-indicator");
        HBox top = new HBox(8, currency, space, indicator);
        top.setAlignment(Pos.CENTER_LEFT);

        String accountType = "SAVINGS".equals(account.accountType())
                ? tr("Compte épargne", "Savings account")
                : tr("Compte courant", "Current account");

        VBox content = new VBox(5, top,
                label(accountType + "  •  " + account.maskedNumber(), "wd-account-number"),
                label(tr("Solde disponible", "Available balance"), "wd-account-caption"),
                label(format(account.balance(), account.currency()), "wd-account-balance"));
        content.setFillWidth(true);

        Button button = new Button();
        button.getStyleClass().add("wd-account");
        button.setGraphic(content);
        button.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setMinWidth(0);
        content.setMinWidth(0);
        content.setMaxWidth(Double.MAX_VALUE);
        content.setMaxHeight(Region.USE_PREF_SIZE);
        content.prefWidthProperty().bind(button.widthProperty().subtract(36)
                .map(width -> Math.max(0, width.doubleValue())));
        button.setAccessibleText(accountType + " " + account.currency());
        button.setOnAction(event -> selectAccount(account));
        return button;
    }

    private void selectAccount(AccountDto account) {
        if (!isCurrentView(entryGeneration) || state != State.SELECT
                || (selectedAccount != null && selectedAccount.id() == account.id())) {
            return;
        }

        // Changing accounts returns all virtual, unsubmitted notes.
        selectedAccount = account;
        plan = new CashDepositPlan(account.currency());
        accountButtons.forEach((id, button) -> {
            button.getStyleClass().remove("wd-selected");
            if (id == account.id()) {
                button.getStyleClass().add("wd-selected");
            }
        });

        controls.clear();
        noteCards.getChildren().clear();

        for (long denomination : plan.denominations()) {
            Label quantity = label("0", "dp-quantity");
            Button remove = new Button("−");
            Button add = new Button("+");
            remove.getStyleClass().add("dp-note-button");
            add.getStyleClass().add("dp-note-button");
            remove.setAccessibleText(tr("Retirer un billet de ", "Remove a note of ")
                    + format(BigDecimal.valueOf(denomination), plan.currency()));
            add.setAccessibleText(tr("Ajouter un billet de ", "Add a note of ")
                    + format(BigDecimal.valueOf(denomination), plan.currency()));
            remove.setOnAction(event -> changeNote(denomination, false));
            add.setOnAction(event -> changeNote(denomination, true));
            HBox actions = new HBox(12, remove, quantity, add);
            actions.setAlignment(Pos.CENTER);
            VBox card = new VBox(8,
                    label(format(BigDecimal.valueOf(denomination), plan.currency()), "dp-note-value"),
                    actions);
            card.setAlignment(Pos.CENTER);
            card.getStyleClass().add("dp-note-card");
            card.setMinWidth(0);
            controls.put(denomination, new NoteControls(card, quantity, remove, add));
            noteCards.getChildren().add(card);
        }

        resizeNotes(noteCards.getWidth());
        rulesLabel.setText(tr("Minimum : ", "Minimum: ")
                + format(plan.rules().minimum(), plan.currency())
                + tr("  |  Maximum : ", "  |  Maximum: ")
                + format(plan.rules().maximum(), plan.currency()));
        updateDraft();
    }

    private void changeNote(long denomination, boolean adding) {
        if (!isCurrentView(entryGeneration) || state != State.SELECT || plan == null) {
            return;
        }
        if (adding) {
            plan.add(denomination);
        } else {
            plan.remove(denomination);
        }
        updateDraft();
    }

    @FXML
    private void handleReset() {
        if (isCurrentView(entryGeneration) && state == State.SELECT && plan != null) {
            plan.clear();
            updateDraft();
        }
    }

    private void updateDraft() {
        int count = plan == null ? 0 : plan.noteCount();
        boolean valid = plan != null && plan.isValid() && state == State.SELECT;
        for (var entry : controls.entrySet()) {
            long denomination = entry.getKey();
            NoteControls c = entry.getValue();
            c.quantity().setText(Integer.toString(plan.count(denomination)));
            c.remove().setDisable(plan.count(denomination) == 0 || state != State.SELECT);
            c.add().setDisable(!plan.canAdd(denomination) || state != State.SELECT);
        }
        banknoteVisual.getStyleClass().removeAll("dp-banknote-usd", "dp-banknote-cdf");
        if (plan != null) {
            banknoteVisual.getStyleClass().add("CDF".equals(plan.currency())
                    ? "dp-banknote-cdf" : "dp-banknote-usd");
        }
        banknoteCount.setText(noteCount(count));
        banknoteVisual.setOpacity(count == 0 ? 0.35 : 1.0);
        noteCountLabel.setText(noteCount(count));
        amountLabel.setText(plan == null ? "0" : format(plan.total(), plan.currency()));
        resetButton.setDisable(count == 0 || state != State.SELECT);
        continueButton.setDisable(!valid);
    }

    @FXML
    private void handleContinue() {
        if (!isCurrentView(entryGeneration) || state != State.SELECT
                || selectedAccount == null || plan == null || !plan.isValid()) {
            return;
        }
        if (context.getDepositService().hasPendingDeposit()
                || context.getDepositService().isProcessing()) {
            showRecovery();
            return;
        }
        confirmationAmount.setText(format(plan.total(), plan.currency()));
        confirmationAccount.setText(tr("Compte : ", "Account: ")
                + selectedAccount.maskedNumber() + "  " + plan.currency());
        confirmationNotes.setText(noteCount(plan.noteCount()));
        confirmationFee.setText(tr("Frais : ", "Fees: ")
                + format(plan.rules().fee(), plan.currency()));
        confirmationNet.setText(tr("Crédit net : ", "Net credit: ")
                + format(plan.rules().netCredit(plan.total()), plan.currency()));
        confirmationNotice.setText(tr("Le compte sera crédité après validation bancaire.",
                "Your account will be credited after bank confirmation."));
        noticeStyle(confirmationNotice, "wd-muted");
        setState(State.CONFIRM);
    }

    @FXML
    private void handleEdit() {
        if (isCurrentView(entryGeneration) && state == State.CONFIRM) {
            setState(State.SELECT);
            updateDraft();
        }
    }

    @FXML
    private void handleConfirm() {
        long generation = entryGeneration;
        if (!isCurrentView(generation) || state != State.CONFIRM
                || selectedAccount == null || plan == null || !plan.isValid()) {
            return;
        }
        var service = context.getDepositService();
        if (service.hasPendingDeposit() || service.isProcessing()) {
            showRecovery();
            return;
        }

        startedHere = true;
        setState(State.SENDING);
        confirmationNotice.setText(tr("Veuillez patienter. Dépôt en cours...",
                "Please wait. Processing your deposit..."));
        noticeStyle(confirmationNotice, "wd-muted");
        try {
            service.deposit(selectedAccount.id(), plan.total()).whenComplete((transaction, error) ->
                    Platform.runLater(() -> finishDeposit(generation, transaction, error)));
        } catch (RuntimeException error) {
            finishDeposit(generation, null, error);
        }
    }

    private void finishDeposit(long generation, TransactionDto transaction, Throwable error) {
        if (!isCurrentView(generation) || state != State.SENDING) {
            return;
        }

        if (error != null) {
            if (terminateIfRejected(error)) {
                return;
            }
            if (context.getDepositService().hasPendingDeposit()
                    || context.getDepositService().isProcessing()) {
                showRecovery();
                return;
            }
            startedHere = false;
            confirmationNotice.setText(tr(
                    "Le dépôt a été refusé. Vérifiez les détails ou réessayez.",
                    "The deposit was rejected. Check the details or try again."));
            noticeStyle(confirmationNotice, "wd-error");
            setState(State.CONFIRM);
            return;
        }
        if (transaction == null) {
            navigation.terminateSession(SessionTerminationReason.SECURITY_ERROR);
            return;
        }
        // Credit is confirmed. No further deposit request is issued.
        showCompletedTransaction(transaction, false);
        refreshBalances(generation);
    }

    private void showRecovery() {
        clearDraft();
        var service = context.getDepositService();
        statusDetails.setText("");
        statusAmount.setText("");

        if (service.isProcessing()) {
            statusTitle.setText(tr("Opération en cours", "Operation in progress"));
            statusNotice.setText(tr("Veuillez attendre la fin du traitement bancaire.",
                    "Please wait for the banking operation to finish."));
            noticeStyle(statusNotice, "wd-muted");
            setState(State.WAITING);
        } else if (service.hasPendingDeposit() && service.canReconcilePending()) {
            statusTitle.setText(tr("Dépôt à vérifier", "Deposit to verify"));
            statusNotice.setText(tr(
                    "Le résultat du dépôt n'est pas confirmé. Vérifiez cette opération. Aucun nouveau crédit ne sera effectué.",
                    "The deposit result is unconfirmed. Check the operation. No new credit will be made."));
            noticeStyle(statusNotice, "wd-warning");
            setState(State.RECOVERY);
        } else if (!service.hasPendingDeposit()) {
            statusTitle.setText(tr("Traitement bancaire terminé", "Bank processing finished"));
            refreshBalances(entryGeneration);
        } else {
            statusTitle.setText(tr("Dépôt temporairement indisponible", "Deposit temporarily unavailable"));
            statusNotice.setText(tr(
                    "Une opération ne peut pas être vérifiée avec cette session. Retournez au menu ou terminez votre session.",
                    "An operation cannot be verified with this session. Return to the menu or end your session."));
            noticeStyle(statusNotice, "wd-warning");
            setState(State.BLOCKED);
        }
    }

    @FXML
    private void handleStatusAction() {
        long generation = entryGeneration;
        if (!isCurrentView(generation)) {
            return;
        }
        if (state == State.REFRESH_FAILED) {
            refreshBalances(generation);
            return;
        }
        if (state != State.RECOVERY) {
            return;
        }

        var service = context.getDepositService();
        if (service.isProcessing() || !service.canReconcilePending()) {
            showRecovery();
            return;
        }
        setState(State.RECONCILING);
        statusNotice.setText(tr("Vérification bancaire en cours...",
                "Checking the previous transaction..."));
        noticeStyle(statusNotice, "wd-muted");

        // Verification is read-only. Never call retryPending() here.
        try {
            service.reconcilePending().whenComplete((result, error) ->
                    Platform.runLater(() -> finishReconciliation(generation, result, error)));
        } catch (RuntimeException error) {
            finishReconciliation(generation, null, error);
        }
    }

    private void finishReconciliation(long generation,
            DepositReconciliationResult result, Throwable error) {
        if (!isCurrentView(generation) || state != State.RECONCILING) {
            return;
        }

        if (error != null) {
            if (terminateIfRejected(error)) {
                return;
            }
            showRecovery();
            if (state == State.RECOVERY) {
                statusNotice.setText(tr(
                        "La vérification a échoué. Réessayez lorsque la connexion est disponible.",
                        "Verification failed. Try again when the connection is available."));
            }
            return;
        }
        if (result == null) {
            navigation.terminateSession(SessionTerminationReason.SECURITY_ERROR);
            return;
        }
        if (result.isUnresolved()) {
            setState(State.RECOVERY);
            statusNotice.setText(tr(
                    "Le résultat reste incertain. Vous pouvez vérifier à nouveau ou terminer la session puis vous réauthentifier.",
                    "The result is still uncertain. Check again or end the session and sign in again."));
            noticeStyle(statusNotice, "wd-warning");
            return;
        }
        if (result.isCompleted() && result.transaction() != null) {
            showCompletedTransaction(result.transaction(), true);
        } else if (result.isNotExecuted()) {
            statusTitle.setText(tr("Dépôt précédent non exécuté", "Previous deposit not executed"));
            statusAmount.setText("");
            statusDetails.setText(tr("Aucun crédit enregistré pour cette opération.",
                    "No credit was recorded for this operation."));
        } else {
            navigation.terminateSession(SessionTerminationReason.SECURITY_ERROR);
            return;
        }
        refreshBalances(generation);
    }

    private void showCompletedTransaction(TransactionDto transaction, boolean recovered) {
        clearDraft();
        statusTitle.setText(recovered
                ? tr("Dépôt précédent confirmé", "Previous deposit confirmed")
                : tr("Dépôt confirmé", "Deposit confirmed"));
        statusAmount.setText(format(transaction.amount().subtract(transaction.fee()),
                transaction.currency()));
        statusDetails.setText(tr("Compte : ", "Account: ")
                + transaction.maskedAccountNumber() + "  " + transaction.currency() + "\n"
                + tr("Montant déposé : ", "Amount deposited: ")
                + format(transaction.amount(), transaction.currency()) + "\n"
                + tr("Frais : ", "Fees: ")
                + format(transaction.fee(), transaction.currency()) + "\n"
                + tr("Solde après cette opération : ", "Balance after this transaction: ")
                + format(transaction.balanceAfter(), transaction.currency()) + "\n"
                + tr("Référence : ", "Reference: ") + transaction.reference());
    }

    private void refreshBalances(long generation) {
        if (!isCurrentView(generation)) {
            return;
        }
        setState(State.REFRESHING);
        statusNotice.setText(tr("Actualisation de vos soldes...", "Updating your balances..."));
        noticeStyle(statusNotice, "wd-muted");
        try {
            context.getAuthenticationService().me().whenComplete((session, error) ->
                    Platform.runLater(() -> finishRefresh(generation, error)));
        } catch (RuntimeException error) {
            finishRefresh(generation, error);
        }
    }

    private void finishRefresh(long generation, Throwable error) {
        if (!isCurrentView(generation) || state != State.REFRESHING) {
            return;
        }
        if (error != null) {
            if (terminateIfRejected(error)) {
                return;
            }
            setState(State.REFRESH_FAILED);
            statusNotice.setText(tr(
                    "L'opération ne sera pas répétée. Réessayez uniquement l'actualisation des soldes ou terminez la session.",
                    "The operation will not be repeated. Retry only the balance refresh or end the session."));
            noticeStyle(statusNotice, "wd-warning");
        } else {
            setState(State.DONE);
            statusNotice.setText(tr("Vos soldes sont à jour. Vous pouvez retourner au menu.",
                    "Your balances are up to date. You can return to the menu."));
            noticeStyle(statusNotice, "wd-success");
        }
    }

    private boolean terminateIfRejected(Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof ApiException apiError
                && (apiError.isUnauthorized() || apiError.isForbidden()
                || "ATM_UNAVAILABLE".equals(apiError.getCode())
                || "SESSION_CHANGED".equals(apiError.getCode()))) {
            navigation.terminateSession(SessionTerminationReason.SECURITY_ERROR);
            return true;
        }
        return false;
    }

    private void setState(State next) {
        state = next;
        boolean selection = next == State.SELECT;
        boolean confirmation = next == State.CONFIRM || next == State.SENDING;
        shown(selectionPane, selection);
        shown(confirmationPane, confirmation);
        shown(statusPane, !selection && !confirmation);
        shown(confirmationProgress, next == State.SENDING);
        shown(statusProgress, next == State.WAITING || next == State.RECONCILING
                || next == State.REFRESHING);
        shown(statusAmount, !statusAmount.getText().isBlank());
        shown(statusDetails, !statusDetails.getText().isBlank());
        confirmButton.setDisable(next != State.CONFIRM);
        editButton.setDisable(next != State.CONFIRM);

        boolean canCheck = next == State.RECOVERY;
        boolean canRefresh = next == State.REFRESH_FAILED;
        shown(statusAction, canCheck || canRefresh);
        statusAction.setDisable(!(canCheck || canRefresh));
        if (canCheck) {
            statusAction.setText(tr("Vérifier le dépôt", "Verify deposit"));
        } else if (canRefresh) {
            statusAction.setText(tr("Actualiser les soldes", "Refresh balances"));
        }

        backButton.setDisable(!(selection || next == State.CONFIRM
                || next == State.BLOCKED || next == State.DONE));
        logoutButton.setDisable(next == State.SENDING || next == State.RECONCILING
                || next == State.REFRESHING);
        backButton.setText(next == State.DONE
                ? tr("← Nouvelle opération", "← New transaction")
                : tr("← Retour au menu", "← Back to menu"));

        if (selection) {
            subtitleLabel.setText(tr("Choisissez votre compte et insérez vos billets virtuels.",
                    "Choose an account and insert your virtual notes."));
        } else if (confirmation) {
            subtitleLabel.setText(tr("Vérifiez les détails de votre dépôt.",
                    "Review your deposit details."));
        } else if (next == State.DONE) {
            subtitleLabel.setText(tr("Vérification bancaire terminée.", "Bank verification complete."));
        } else {
            subtitleLabel.setText(tr("Vérification bancaire sécurisée.", "Secure banking verification."));
        }

        boolean resolved = next == State.DONE;
        boolean resultKnown = next == State.REFRESHING || next == State.REFRESH_FAILED || resolved;
        step(selectionStep, selection, startedHere && !selection);
        step(confirmationStep, confirmation || next == State.WAITING
                || next == State.RECOVERY || next == State.RECONCILING,
                startedHere && resultKnown);
        step(resultStep, resultKnown && !resolved, resolved);
        if (resolved && startedHere) {
            step(selectionStep, false, true);
            step(confirmationStep, false, true);
        }
    }

    @FXML
    private void handleBack() {
        if (!isCurrentView(entryGeneration) || backButton.isDisabled()) {
            return;
        }
        try {
            navigation.navigateTo(Screen.DASHBOARD);
        } catch (IOException | RuntimeException error) {
            navigation.terminateSession(SessionTerminationReason.SECURITY_ERROR);
        }
    }

    @FXML
    private void handleLogout() {
        if (active && !logoutButton.isDisabled()) {
            navigation.terminateSession(SessionTerminationReason.USER_LOGOUT);
        }
    }

    @Override
    public void onSessionUpdate(SessionSnapshot snapshot) {
        if (!active || !snapshot.authenticated() || snapshot.generation() != entryGeneration) {
            return;
        }
        long seconds = Math.max(0, Math.min(snapshot.remainingSeconds(), snapshot.idleRemainingSeconds()));
        timerLabel.setText(String.format("%02d:%02d", seconds / 60, seconds % 60));
        boolean warning = context.getSessionMonitor().isWarning(snapshot);
        timerLabel.getStyleClass().remove("wd-timer-warning");
        if (warning) {
            timerLabel.getStyleClass().add("wd-timer-warning");
        }
        warningLabel.setText(warning
                ? tr("Votre session expire bientôt.", "Your session will expire soon.") : "");
        shown(warningLabel, warning);

        // A prior request may have finished while this view was being opened.
        if (state == State.WAITING && !context.getDepositService().isProcessing()) {
            if (context.getDepositService().hasPendingDeposit()) {
                showRecovery();
            } else {
                statusTitle.setText(tr("Traitement bancaire terminé", "Bank processing finished"));
                statusDetails.setText("");
                statusAmount.setText("");
                refreshBalances(entryGeneration);
            }
        }
    }

    @Override
    public void onExit() {
        active = false;
        entryGeneration = -1;
        startedHere = false;
        clearDraft();
        for (Label label : new Label[]{cardLabel, terminalLabel, timerLabel, warningLabel,
                amountLabel, noteCountLabel, banknoteCount, rulesLabel, confirmationAmount,
                confirmationAccount, confirmationNotes, confirmationFee, confirmationNet,
                confirmationNotice, statusTitle, statusAmount, statusDetails, statusNotice}) {
            label.setText("");
        }
        shown(selectionPane, false);
        shown(confirmationPane, false);
        shown(statusPane, false);
        backButton.setDisable(true);
        logoutButton.setDisable(true);
        // Never cancel a financial future when leaving this view.
    }

    private void clearDraft() {
        if (plan != null) {
            plan.clear();
        }
        plan = null;
        selectedAccount = null;
        accountsContainer.getChildren().clear();
        noteCards.getChildren().clear();
        accountButtons.clear();
        controls.clear();
        for (Label label : new Label[]{amountLabel, noteCountLabel, banknoteCount,
                rulesLabel, confirmationAmount, confirmationAccount, confirmationNotes,
                confirmationFee, confirmationNet}) {
            label.setText("");
        }
    }

    private boolean isCurrentView(long generation) {
        if (!active || entryGeneration != generation || navigation.isSessionEnding()
                || context.getApplicationShutdownManager().isShuttingDown()) {
            return false;
        }
        SessionSnapshot snapshot = context.getSessionManager().snapshot();
        return snapshot.authenticated() && snapshot.generation() == generation;
    }

    private void resizeColumns(double width) {
        if (width <= 0) {
            return;
        }
        double left = width >= 900 ? Math.min(400, (width - 20) * 0.38) : width;
        double right = width >= 900 ? width - left - 21 : width;
        accountColumn.setPrefWidth(left);
        cashColumn.setPrefWidth(right);
    }

    private void resizeNotes(double width) {
        if (width <= 0) {
            return;
        }
        double cardWidth = width >= 390 ? (width - 14) / 2 : width;
        controls.values().forEach(c -> c.card().setPrefWidth(cardWidth));
    }

    private static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        label.setWrapText(true);
        return label;
    }

    private static void shown(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static void step(Label label, boolean active, boolean complete) {
        label.getStyleClass().removeAll("wd-step-active", "dp-step-complete");
        if (complete) {
            label.getStyleClass().add("dp-step-complete");
        } else if (active) {
            label.getStyleClass().add("wd-step-active");
        }
    }

    private static void noticeStyle(Label label, String style) {
        label.getStyleClass().removeAll("wd-muted", "wd-warning", "wd-error", "wd-success");
        label.getStyleClass().add(style);
    }

    private String noteCount(int count) {
        return count + (count == 1 ? tr(" billet", " note") : tr(" billets", " notes"));
    }

    private String format(BigDecimal amount, String currency) {
        return MoneyFormatter.format(amount, currency, context.getLanguageManager().isFrench());
    }

    private String tr(String fr, String en) {
        return context.getLanguageManager().translate(fr, en);
    }
}
