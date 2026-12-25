/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.dto.TransactionDto;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.Screen;
import com.smartatm.desktop.navigation.ScreenController;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionManager;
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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import org.kordamp.ikonli.javafx.FontIcon;

import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class TransactionHistoryController implements ScreenController {

    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label cardLabel;
    @FXML private Label terminalLabel;
    @FXML private Label timerLabel;
    @FXML private Label warningLabel;
    @FXML private Label summaryLabel;
    @FXML private Label stateTitle;
    @FXML private Label stateMessage;

    @FXML private VBox transactionsContainer;
    @FXML private VBox stateCard;
    @FXML private ProgressIndicator loadingIndicator;

    @FXML private Button refreshButton;
    @FXML private Button retryButton;
    @FXML private Button backButton;
    @FXML private Button logoutButton;

    private ApplicationContext context;
    private NavigationManager navigation;

    private boolean active;
    private boolean loading;
    private long entryGeneration;
    private long requestSequence;

    @Override
    public void configure(
            ApplicationContext context,
            NavigationManager navigation
    ) {
        this.context = context;
        this.navigation = navigation;
    }

    @Override
    public void onEnter() {

        SessionManager manager = context.getSessionManager();
        BankingSession session;

        synchronized (manager) {
            session = manager.requireSession();
            entryGeneration = manager.generation();
        }

        active = true;
        loading = false;

        titleLabel.setText(tr(
                "Historique des transactions",
                "Transaction history"
        ));

        subtitleLabel.setText(tr(
                "Consultez vos dernières opérations bancaires.",
                "View your latest banking transactions."
        ));

        cardLabel.setText(session.card().maskedNumber());
        terminalLabel.setText(session.terminal().code());

        refreshButton.setText(tr("Actualiser", "Refresh"));
        retryButton.setText(tr("Réessayer", "Try again"));
        backButton.setText(tr("Retour au menu", "Back to menu"));
        logoutButton.setText(tr("Terminer la session", "End session"));

        backButton.setDisable(false);
        logoutButton.setDisable(false);

        onSessionUpdate(manager.snapshot());
        loadHistory();
    }

    private boolean isActiveView() {

        return active
                && navigation.getCurrentScreen() == Screen.HISTORY
                && navigation.getCurrentController() == this
                && !navigation.isSessionEnding()
                && !context.getSessionLifecycleManager().isTerminating()
                && !context.getApplicationShutdownManager().isShuttingDown();
    }

    private boolean isCurrentView() {

        if (!isActiveView()) {
            return false;
        }

        SessionSnapshot snapshot = context.getSessionManager().snapshot();

        return snapshot.authenticated()
                && snapshot.generation() == entryGeneration;
    }

    @FXML
    private void handleRefresh() {
        loadHistory();
    }

    private void loadHistory() {

        if (loading || !isCurrentView()) {
            return;
        }

        loading = true;
        long request = ++requestSequence;

        clearRows();
        refreshButton.setDisable(true);
        retryButton.setDisable(true);

        showState(
                tr("Chargement de vos transactions", "Loading your transactions"),
                tr("Veuillez patienter quelques instants.", "Please wait a moment."),
                true,
                false
        );

        try {
            context.getTransactionHistoryService()
                    .getTransactions()
                    .whenComplete((transactions, error) ->
                            Platform.runLater(() ->
                                    finishRequest(request, transactions, error)
                            )
                    );
        } catch (RuntimeException exception) {
            finishRequest(request, null, exception);
        }
    }

    private void finishRequest(
            long request,
            List<TransactionDto> transactions,
            Throwable error
    ) {

        // A reply must never update a screen that was left or replaced.
        if (request != requestSequence || !isActiveView()) {
            return;
        }

        loading = false;

        // Recheck at the JavaFX boundary, not only inside the HTTP service.
        if (!isCurrentView()) {
            maskSensitiveData();
            return;
        }

        refreshButton.setDisable(false);
        retryButton.setDisable(false);

        if (error != null) {
            showError(error);
            return;
        }

        if (transactions == null) {
            showState(
                    tr("Historique indisponible", "History unavailable"),
                    tr("Impossible de vérifier les données. Réessayez.",
                            "Unable to verify the data. Please try again."),
                    false,
                    true
            );
            return;
        }

        if (transactions.isEmpty()) {
            showState(
                    tr("Aucune transaction", "No transactions"),
                    tr("Vos prochaines opérations apparaîtront ici.",
                            "Your next transactions will appear here."),
                    false,
                    false
            );
            return;
        }

        // Do not render an unverified result or a partial failed list.
        try {
            List<Node> rows = transactions.stream()
                    .map(this::createTransactionRow)
                    .map(Node.class::cast)
                    .toList();

            if (!isCurrentView()) {
                maskSensitiveData();
                return;
            }

            transactionsContainer.getChildren().setAll(rows);

            int count = rows.size();

            summaryLabel.setText(count == 1
                    ? tr("Dernière opération", "Latest transaction")
                    : tr(count + " dernières opérations",
                            count + " latest transactions"));

            setShown(summaryLabel, true);
            setShown(transactionsContainer, true);
            setShown(stateCard, false);

        } catch (RuntimeException exception) {
            clearRows();
            showError(exception);
        }
    }

    private VBox createTransactionRow(TransactionDto transaction) {

        boolean deposit = transaction.isDeposit();

        FontIcon icon = new FontIcon();
        icon.setIconLiteral(deposit ? "mdi2w-wallet" : "mdi2c-cash-minus");
        icon.setIconSize(23);
        icon.getStyleClass().add("icon-accent");

        StackPane iconBox = new StackPane(icon);
        iconBox.getStyleClass().add("history-row-icon");

        Label description = label(
                deposit
                        ? tr("Dépôt d'espèces", "Cash deposit")
                        : tr("Retrait d'espèces", "Cash withdrawal"),
                "history-row-title"
        );

        Label account = label(
                transaction.currency() + "  •  "
                        + transaction.maskedAccountNumber(),
                "history-account"
        );

        Label date = label(
                formatDate(transaction),
                "history-meta"
        );

        VBox details = new VBox(4, description, account, date);
        details.setMinWidth(0);
        HBox.setHgrow(details, Priority.ALWAYS);

        Label amount = label(
                (deposit ? "+" : "-") + MoneyFormatter.format(
                        deposit
                                ? transaction.amount().subtract(transaction.fee())
                                : transaction.totalDebit(),
                        transaction.currency(),
                        context.getLanguageManager().isFrench()
                ),
                "history-amount"
        );

        if (deposit) {
            amount.getStyleClass().add("history-amount-credit");
        }

        amount.setWrapText(false);
        amount.setMinWidth(Label.USE_PREF_SIZE);

        Label status = label(
                tr("Effectué", "Completed"),
                "history-status"
        );
        status.setWrapText(false);

        VBox amountBox = new VBox(7, amount, status);
        amountBox.setAlignment(Pos.CENTER_RIGHT);
        amountBox.setMinWidth(VBox.USE_PREF_SIZE);

        HBox main = new HBox(13, iconBox, details, amountBox);
        main.setAlignment(Pos.CENTER_LEFT);
        main.setMinWidth(0);

        Label reference = label(
                tr("Référence : ", "Reference: ")
                        + transaction.reference(),
                "history-meta"
        );

        VBox row = new VBox(10, main, reference);
        row.setMinWidth(0);
        row.getStyleClass().add("history-row");

        if (transaction.fee().signum() > 0) {
            row.getChildren().add(label(
                    tr("Frais : ", "Fee: ")
                            + MoneyFormatter.format(
                                    transaction.fee(),
                                    transaction.currency(),
                                    context.getLanguageManager().isFrench()
                            ),
                    "history-meta"
            ));
        }

        return row;
    }

    private Label label(String text, String style) {

        Label label = new Label(text);
        label.getStyleClass().add(style);
        label.setWrapText(true);
        label.setMinWidth(0);

        return label;
    }

    private String formatDate(TransactionDto transaction) {

        Locale locale = context.getLanguageManager().isFrench()
                ? Locale.FRENCH
                : Locale.ENGLISH;

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(
                "dd MMM uuuu, HH:mm",
                locale
        );

        return transaction.createdAt()
                .atZoneSameInstant(ZoneId.systemDefault())
                .format(formatter);
    }

    private void showError(Throwable error) {

        clearRows();

        Throwable cause = error;

        while (cause instanceof CompletionException
                && cause.getCause() != null) {
            cause = cause.getCause();
        }

        String message;

        if (cause instanceof ApiException apiError
                && apiError.isNetworkError()) {

            message = tr(
                    "Connexion au serveur impossible. Vérifiez le réseau "
                            + "et réessayez.",
                    "Unable to reach the server. Check your connection "
                            + "and try again."
            );

        } else {

            message = tr(
                    "Impossible de charger l'historique. Réessayez.",
                    "Unable to load transaction history. Please try again."
            );
        }

        showState(
                tr("Historique indisponible", "History unavailable"),
                message,
                false,
                true
        );
    }

    private void showState(
            String title,
            String message,
            boolean busy,
            boolean retry
    ) {

        stateTitle.setText(title);
        stateMessage.setText(message);

        setShown(loadingIndicator, busy);
        setShown(retryButton, retry);
        setShown(stateCard, true);
    }

    private void clearRows() {

        transactionsContainer.getChildren().clear();
        summaryLabel.setText("");

        setShown(transactionsContainer, false);
        setShown(summaryLabel, false);
    }

    private static void setShown(Node node, boolean shown) {
        node.setVisible(shown);
        node.setManaged(shown);
    }

    @Override
    public void onSessionUpdate(SessionSnapshot snapshot) {

        if (!active) {
            return;
        }

        if (!snapshot.authenticated()
                || snapshot.generation() != entryGeneration) {

            maskSensitiveData();
            return;
        }

        long seconds = Math.min(
                snapshot.remainingSeconds(),
                snapshot.idleRemainingSeconds()
        );

        timerLabel.setText(String.format(
                Locale.ROOT,
                "%02d:%02d",
                seconds / 60,
                seconds % 60
        ));

        timerLabel.setAccessibleText(tr(
                "Temps restant : ",
                "Time remaining: "
        ) + timerLabel.getText());

        boolean warning = context.getSessionMonitor().isWarning(snapshot);

        timerLabel.getStyleClass().remove("history-timer-warning");

        if (warning) {
            timerLabel.getStyleClass().add("history-timer-warning");
        }

        warningLabel.setText(warning
                ? tr("Votre session expire bientôt.",
                        "Your session will expire soon.")
                : "");

        setShown(warningLabel, warning);
    }

    @FXML
    private void handleBack() {

        if (!isCurrentView()) {
            return;
        }

        try {
            navigation.navigateTo(Screen.DASHBOARD);

        } catch (IOException | RuntimeException exception) {
            exception.printStackTrace();
            navigation.terminateSession(SessionTerminationReason.SECURITY_ERROR);
        }
    }

    @FXML
    private void handleLogout() {

        if (!isCurrentView()) {
            return;
        }

        maskSensitiveData();
        navigation.terminateSession(SessionTerminationReason.USER_LOGOUT);
    }

    private void maskSensitiveData() {

        clearRows();

        cardLabel.setText("");
        terminalLabel.setText("");
        timerLabel.setText("");
        timerLabel.setAccessibleText("");
        warningLabel.setText("");
        stateTitle.setText("");
        stateMessage.setText("");

        setShown(warningLabel, false);
        setShown(stateCard, false);
        setShown(loadingIndicator, false);
        setShown(retryButton, false);

        refreshButton.setDisable(true);
        retryButton.setDisable(true);
        backButton.setDisable(true);
        logoutButton.setDisable(true);
    }

    private String tr(String fr, String en) {
        return context.getLanguageManager().translate(fr, en);
    }

    @Override
    public void onExit() {

        active = false;
        loading = false;
        requestSequence++;

        maskSensitiveData();
    }
}
