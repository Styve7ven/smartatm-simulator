/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.dto.AccountDto;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.Screen;
import com.smartatm.desktop.navigation.ScreenController;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionSnapshot;
import com.smartatm.desktop.session.SessionTerminationReason;
import com.smartatm.desktop.util.MoneyFormatter;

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
public final class BalanceController
        implements ScreenController {

    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label cardLabel;
    @FXML private Label timerLabel;
    @FXML private Label warningLabel;
    @FXML private Label informationLabel;
    @FXML private Label terminalLabel;
    @FXML private Label versionLabel;
    @FXML private Label securityLabel;

    @FXML private HBox accountsContainer;

    @FXML private Button backButton;
    @FXML private Button logoutButton;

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

        BankingSession session =
                context.getSessionManager()
                        .requireSession();

        active = true;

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

        titleLabel.setText(tr(
                "Consultation du solde",
                "Balance inquiry"
        ));

        subtitleLabel.setText(tr(
                "Consultez les soldes de vos comptes bancaires.",
                "View your bank account balances."
        ));

        cardLabel.setText(
                session.card().maskedNumber()
        );

        informationLabel.setText(tr(
                "Soldes enregistrés pour votre session bancaire.",
                "Balances recorded for your banking session."
        ));

        backButton.setText(tr(
                "Retour au menu",
                "Back to menu"
        ));

        logoutButton.setText(tr(
                "Terminer la session",
                "End session"
        ));

        warningLabel.setText("");

        accountsContainer.getChildren().clear();

        for (AccountDto account : session.accounts()) {

            accountsContainer.getChildren().add(
                    createBalanceCard(account)
            );
        }

        onSessionUpdate(
                context.getSessionManager().snapshot()
        );
    }

    private VBox createBalanceCard(
            AccountDto account
    ) {

        Label currencyLabel = new Label(
                account.currency()
        );

        currencyLabel.getStyleClass().add(
                "balance-currency"
        );

        Label accountTypeLabel = new Label(
                translateAccountType(
                        account.accountType()
                )
        );

        accountTypeLabel.getStyleClass().add(
                "text-muted"
        );

        Label accountNumberLabel = new Label(
                account.maskedNumber()
        );

        accountNumberLabel.getStyleClass().add(
                "balance-account-number"
        );

        Label captionLabel = new Label(tr(
                "Solde disponible",
                "Available balance"
        ));

        captionLabel.getStyleClass().add(
                "text-muted"
        );

        Label amountLabel = new Label(

                MoneyFormatter.format(
                        account.balance(),
                        account.currency(),
                        context.getLanguageManager()
                                .isFrench()
                )
        );

        amountLabel.getStyleClass().add(
                "balance-amount"
        );

        for (Label label : new Label[]{
                currencyLabel, accountTypeLabel, accountNumberLabel,
                captionLabel, amountLabel
        }) {
            label.setWrapText(true);
            label.setMinWidth(0);
        }

        VBox card = new VBox(
                8,
                currencyLabel,
                accountTypeLabel,
                accountNumberLabel,
                captionLabel,
                amountLabel
        );

        card.setAlignment(Pos.CENTER_LEFT);
        card.setMinWidth(0);
        card.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(card, Priority.ALWAYS);

        card.getStyleClass().add(
                "balance-card"
        );

        return card;
    }

    private String translateAccountType(
            String accountType
    ) {

        return switch (accountType) {

            case "CURRENT" -> tr(
                    "Compte courant",
                    "Current account"
            );

            case "SAVINGS" -> tr(
                    "Compte épargne",
                    "Savings account"
            );

            default -> accountType;
        };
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

        warningLabel.setText(

                warning

                        ? tr(
                                "Votre session expire bientôt.",
                                "Your session will expire soon."
                        )

                        : ""
        );
    }

    @FXML
    private void handleBack() {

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
                    Screen.DASHBOARD
            );

        } catch (IOException | RuntimeException exception) {

            if (active) {

                warningLabel.setText(tr(
                        "Impossible de retourner au menu.",
                        "Unable to return to the menu."
                ));

            } else {

                navigation.terminateSession(
                        SessionTerminationReason.CARD_EJECTED
                );
            }
        }
    }

    @FXML
    private void handleLogout() {

        if (!active) {

            return;
        }

        backButton.setDisable(true);
        logoutButton.setDisable(true);

        navigation.terminateSession(
                SessionTerminationReason.USER_LOGOUT
        );
    }

    private String formatTime(long seconds) {

        return String.format(
                "%02d:%02d",
                seconds / 60,
                seconds % 60
        );
    }

    private String tr(String fr, String en) {

        return context.getLanguageManager()
                .translate(fr, en);
    }

    @Override
    public void onExit() {

        active = false;

        accountsContainer.getChildren().clear();

        cardLabel.setText("");
        timerLabel.setText("");
        warningLabel.setText("");
        informationLabel.setText("");

        backButton.setDisable(true);
        logoutButton.setDisable(true);
    }
}
