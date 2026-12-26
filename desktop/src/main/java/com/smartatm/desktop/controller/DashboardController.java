/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.ScreenController;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionSnapshot;
import com.smartatm.desktop.session.SessionTerminationReason;
import com.smartatm.desktop.util.MoneyFormatter;
import com.smartatm.desktop.navigation.Screen;
import java.io.IOException;

import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 *
 * @author styve-ndabo
 */
public final class DashboardController
        implements ScreenController {

    @FXML private Label welcomeLabel;
    @FXML private Label statusLabel;
    @FXML private Label cardLabel;
    @FXML private Label timerLabel;
    @FXML private Label terminalLabel;
    @FXML private Label versionLabel;
    @FXML private Label securityLabel;

    @FXML private HBox accountsContainer;

    @FXML private Button logoutButton;

    @FXML private Button balanceButton;

    @FXML private Button withdrawalButton;

    @FXML private Button depositButton;

    @FXML private Button historyButton;

    private ApplicationContext context;

    private NavigationManager navigation;

    private boolean active;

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

        active = true;

        BankingSession session =
                context.getSessionManager()
                        .requireSession();

        terminalLabel.setText(
                AppConfig.TERMINAL_ID
        );

        versionLabel.setText(
                "v" + AppConfig.APP_VERSION
        );

        securityLabel.setText(tr(
                "Session bancaire sécurisée",
                "Secure banking experience"
        ));

        welcomeLabel.setText(
                tr("Bienvenue, ", "Welcome, ")
                + session.customer().fullName()
        );

        statusLabel.setText(tr(
                "Choisissez une opération bancaire.",
                "Choose a banking operation."
        ));

        cardLabel.setText(
                session.card().maskedNumber()
        );

        logoutButton.setText(tr(
                "Terminer la session",
                "End session"
        ));

        balanceButton.setText(tr(
                "Consulter mon solde",
                "Check my balance"
        ));

        withdrawalButton.setText(tr(
                "Retirer de l'argent",
                "Withdraw cash"
        ));

        depositButton.setText(tr(
                "Déposer de l'argent",
                "Deposit cash"
        ));

        historyButton.setText(tr(
                "Voir mes transactions",
                "View my transactions"
        ));

        accountsContainer.getChildren().clear();

        for (AccountDto account : session.accounts()) {

            accountsContainer.getChildren().add(
                    createAccountPreview(account)
            );
        }

        onSessionUpdate(
                context.getSessionManager().snapshot()
        );
    }

    private String tr(String fr, String en) {

        return context.getLanguageManager()
                .translate(fr, en);
    }

    private VBox createAccountPreview(
        AccountDto account
    ) {

        Label title = new Label(
                tr("Compte ", "Account ")
                + account.currency()
        );

        title.getStyleClass().add(
                "text-accent"
        );

        Label balance = new Label(

                MoneyFormatter.format(
                        account.balance(),
                        account.currency(),
                        context.getLanguageManager()
                                .isFrench()
                )
        );

        balance.getStyleClass().add(
                "account-preview-amount"
        );

        Label description = new Label(tr(
                "Solde disponible",
                "Available balance"
        ));

        description.getStyleClass().add(
                "text-muted"
        );

        title.setWrapText(true);
        title.setMinWidth(0);
        balance.setWrapText(true);
        balance.setMinWidth(0);
        description.setWrapText(true);
        description.setMinWidth(0);

        VBox box = new VBox(
                8,
                title,
                balance,
                description
        );

        box.setAlignment(Pos.CENTER_LEFT);
        box.setMinWidth(0);
        box.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(box, Priority.ALWAYS);

        box.getStyleClass().add(
                "account-preview"
        );

        return box;
    }

    @Override
    public void onSessionUpdate(
            SessionSnapshot snapshot
    ) {

        if (!active || !snapshot.authenticated()) {

            return;
        }

        timerLabel.setText(
                tr("Session : ", "Session: ")
                + formatTime(
                        snapshot.remainingSeconds()
                )
                + "   |   "
                + tr("Inactivité : ", "Idle: ")
                + formatTime(
                        snapshot.idleRemainingSeconds()
                )
        );

        boolean warning =
                context.getSessionMonitor()
                        .isWarning(snapshot);

        timerLabel.getStyleClass().removeAll(
                "text-muted",
                "session-timer-warning"
        );

        timerLabel.getStyleClass().add(
                warning
                        ? "session-timer-warning"
                        : "text-muted"
        );

        statusLabel.getStyleClass().removeAll(
                "text-accent",
                "session-expiration-warning"
        );

        if (warning) {

            statusLabel.setText(tr(
                    "Votre session expire bientôt.",
                    "Your session will expire soon."
            ));

            statusLabel.getStyleClass().add(
                    "session-expiration-warning"
            );

        } else {

            statusLabel.setText(tr(
                    "Choisissez une opération bancaire.",
                    "Choose a banking operation."
            ));

            statusLabel.getStyleClass().add(
                    "text-accent"
            );
        }
    }

    private String formatTime(long seconds) {

        return String.format(
                "%02d:%02d",
                seconds / 60,
                seconds % 60
        );
    }

    @FXML
    private void handleLogout() {

        if (!active) {

            return;
        }

        logoutButton.setDisable(true);

        navigation.terminateSession(
                SessionTerminationReason.USER_LOGOUT
        );
    }

    @Override
    public void onExit() {

        active = false;

        accountsContainer.getChildren().clear();

        welcomeLabel.setText("");

        cardLabel.setText("");

        timerLabel.setText("");

        statusLabel.setText("");

        logoutButton.setDisable(true);

        balanceButton.setDisable(true);
        depositButton.setDisable(true);
    }

    @FXML
    private void handleBalance() {

        if (!active) {

            return;
        }

        if (!context.getSessionManager()
                .isAuthenticated()) {

            navigation.terminateSession(
                    SessionTerminationReason.SESSION_INVALID
            );

            return;
        }

        try {

            navigation.navigateTo(
                    Screen.BALANCE
            );

        } catch (IOException | RuntimeException exception) {

            if (active) {

                statusLabel.setText(tr(
                        "Impossible d'ouvrir la consultation du solde.",
                        "Unable to open balance inquiry."
                ));

            } else {

                navigation.terminateSession(
                        SessionTerminationReason.SECURITY_ERROR
                );
            }
        }
    }

    @FXML
    private void handleWithdrawal() {

        if (!active) {
            return;
        }

        try {

            navigation.navigateTo(Screen.WITHDRAWAL);

        } catch (IOException | RuntimeException exception) {

            exception.printStackTrace();

            navigation.terminateSession(
                    SessionTerminationReason.SECURITY_ERROR
            );
        }
    }

    @FXML
    private void handleDeposit() {

        if (!active) {
            return;
        }

        if (!context.getSessionManager().isAuthenticated()) {
            navigation.terminateSession(
                    SessionTerminationReason.SESSION_INVALID
            );
            return;
        }

        try {
            navigation.navigateTo(Screen.DEPOSIT);
        } catch (IOException | RuntimeException exception) {
            exception.printStackTrace();
            navigation.terminateSession(
                    SessionTerminationReason.SECURITY_ERROR
            );
        }
    }

    @FXML
    private void handleHistory() {

        if (!active) {
            return;
        }

        if (!context.getSessionManager().isAuthenticated()) {

            navigation.terminateSession(
                    SessionTerminationReason.SESSION_INVALID
            );

            return;
        }

        try {

            navigation.navigateTo(Screen.HISTORY);

        } catch (IOException | RuntimeException exception) {

            exception.printStackTrace();

            navigation.terminateSession(
                    SessionTerminationReason.SECURITY_ERROR
            );
        }
    }
}