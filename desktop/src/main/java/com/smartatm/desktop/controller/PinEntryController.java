/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.model.DemoCard;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.Screen;
import com.smartatm.desktop.navigation.ScreenController;

import javafx.application.Platform;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class PinEntryController
        implements ScreenController {

    @FXML private BorderPane root;

    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label cardLabel;
    @FXML private Label messageLabel;
    @FXML private Label terminalLabel;
    @FXML private Label versionLabel;
    @FXML private Label securityLabel;

    @FXML private HBox pinIndicators;
    @FXML private GridPane keypad;

    @FXML private Button confirmButton;
    @FXML private Button cancelButton;

    @FXML private ProgressIndicator progressIndicator;

    private ApplicationContext context;
    private NavigationManager navigation;

    private DemoCard selectedCard;

    private final char[] pin = new char[4];

    private int pinLength;

    private boolean busy;
    private boolean cardRejected;
    private boolean active;

    private final EventHandler<KeyEvent> keyboardHandler =
            this::handleKeyboard;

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

        selectedCard = context.getSelectedCard()
                .orElseThrow();

        terminalLabel.setText(AppConfig.TERMINAL_ID);

        versionLabel.setText(
                "v" + AppConfig.APP_VERSION
        );

        cardLabel.setText(
                selectedCard.getMaskedNumber()
        );

        applyLanguage();
        buildKeypad();
        clearPin();
        setBusy(false);

        root.getScene().addEventFilter(
                KeyEvent.KEY_PRESSED,
                keyboardHandler
        );

        root.requestFocus();
    }

    @Override
    public void onExit() {

        active = false;

        clearPin();

        if (root.getScene() != null) {

            root.getScene().removeEventFilter(
                    KeyEvent.KEY_PRESSED,
                    keyboardHandler
            );
        }
    }

    private String tr(String fr, String en) {

        return context.getLanguageManager()
                .translate(fr, en);
    }

    private void applyLanguage() {

        titleLabel.setText(tr(
                "Saisissez votre code PIN",
                "Enter your PIN"
        ));

        subtitleLabel.setText(tr(
                "Veuillez saisir votre code confidentiel à 4 chiffres.",
                "Please enter your 4-digit security code."
        ));

        confirmButton.setText(tr(
                "Valider mon PIN",
                "Confirm my PIN"
        ));

        cancelButton.setText(tr(
                "Annuler et éjecter la carte",
                "Cancel and eject card"
        ));

        securityLabel.setText(tr(
                "Votre code PIN est confidentiel.",
                "Your PIN is confidential."
        ));
    }

    private void buildKeypad() {

        keypad.getChildren().clear();

        String[] keys = {
            "1", "2", "3",
            "4", "5", "6",
            "7", "8", "9",
            "C", "0", "⌫"
        };

        for (int i = 0; i < keys.length; i++) {

            String key = keys[i];

            Button button = new Button(key);

            button.getStyleClass().add("pin-key");

            button.setFocusTraversable(false);

            if ("C".equals(key)) {
                button.getStyleClass().add(
                        "pin-key-clear"
                );
            }

            button.setOnAction(
                    event -> handleKey(key)
            );

            keypad.add(
                    button,
                    i % 3,
                    i / 3
            );
        }
    }

    private void handleKey(String key) {

        if (busy || cardRejected || !active) {
            return;
        }

        messageLabel.setText("");

        switch (key) {

            case "C" -> clearPin();

            case "⌫" -> removeDigit();

            default -> {

                if (key.matches("[0-9]")) {
                    appendDigit(key.charAt(0));
                }
            }
        }
    }

    private void appendDigit(char digit) {

        if (pinLength >= pin.length) {
            return;
        }

        pin[pinLength++] = digit;

        updateIndicators();
    }

    private void removeDigit() {

        if (pinLength == 0) {
            return;
        }

        pin[--pinLength] = '\0';

        updateIndicators();
    }

    private void clearPin() {

        Arrays.fill(pin, '\0');

        pinLength = 0;

        updateIndicators();
    }

    private void updateIndicators() {

        for (int i = 0;
                i < pinIndicators.getChildren().size();
                i++) {

            Label indicator = (Label)
                    pinIndicators.getChildren().get(i);

            indicator.setText(
                    i < pinLength ? "●" : ""
            );

            indicator.getStyleClass().remove(
                    "pin-indicator-active"
            );

            if (i == pinLength) {

                indicator.getStyleClass().add(
                        "pin-indicator-active"
                );
            }
        }

        confirmButton.setDisable(
                busy
                || cardRejected
                || pinLength != pin.length
        );
    }

    private void handleKeyboard(KeyEvent event) {

        if (!active) {
            return;
        }

        KeyCode code = event.getCode();

        if (code == KeyCode.ENTER) {

            handleConfirm();
            event.consume();

        } else if (code == KeyCode.BACK_SPACE) {

            handleKey("⌫");
            event.consume();

        } else if (code == KeyCode.DELETE) {

            handleKey("C");
            event.consume();

        } else if (code.isDigitKey()
                && !event.isControlDown()
                && !event.isAltDown()
                && !event.isMetaDown()) {

            String text = event.getText();

            if (text != null
                    && text.matches("[0-9]")) {

                handleKey(text);
            }

            event.consume();
        }
    }

    @FXML
    private void handleConfirm() {

        if (busy
                || cardRejected
                || !active
                || pinLength != pin.length) {
            return;
        }

        String submittedPin = new String(pin);

        setBusy(true);

        clearPin();

        showMessage(tr(
                "Authentification en cours...",
                "Authenticating..."
        ), false);

        context.getAuthenticationService()
                .login(
                        selectedCard.getCardNumber(),
                        submittedPin
                )
                .whenComplete((session, error) -> {

                    Platform.runLater(() -> {

                        if (!active) {

                            if (session != null) {

                                context.getAuthenticationService()
                                        .logoutIfCurrent(session);
                            }

                            return;
                        }

                        if (error != null) {

                            setBusy(false);

                            handleAuthenticationError(error);

                            return;
                        }

                        try {

                            navigation.navigateTo(
                                    Screen.DASHBOARD
                            );

                        } catch (IOException
                                | RuntimeException exception) {

                            context.getAuthenticationService()
                                    .logoutIfCurrent(session);

                            setBusy(false);

                            showMessage(tr(
                                    "Impossible d'ouvrir le menu bancaire.",
                                    "Unable to open the banking menu."
                            ), true);
                        }
                    });
                });
    }

    private void setBusy(boolean value) {

        busy = value;

        keypad.setDisable(
                value || cardRejected
        );

        cancelButton.setDisable(value);

        progressIndicator.setVisible(value);
        progressIndicator.setManaged(value);

        updateIndicators();
    }

    private void showMessage(
            String message,
            boolean error
    ) {

        messageLabel.setText(message);

        messageLabel.getStyleClass().removeAll(
                "pin-message-error",
                "pin-message-info"
        );

        messageLabel.getStyleClass().add(
                error
                    ? "pin-message-error"
                    : "pin-message-info"
        );
    }

    private void handleAuthenticationError(
            Throwable error
    ) {

        Throwable cause = error;

        while (cause instanceof CompletionException
                && cause.getCause() != null) {

            cause = cause.getCause();
        }

        if (!(cause instanceof ApiException apiError)) {

            showMessage(tr(
                    "Une erreur inattendue est survenue.",
                    "An unexpected error occurred."
            ), true);

            return;
        }

        String code = apiError.getCode() == null
                ? ""
                : apiError.getCode();

        cardRejected = switch (code) {

            case "CARD_BLOCKED",
                 "CARD_EXPIRED",
                 "CARD_INACTIVE",
                 "CUSTOMER_INACTIVE",
                 "NO_ACTIVE_ACCOUNTS" -> true;

            default -> false;
        };

        String message = switch (code) {

            case "INVALID_CREDENTIALS" -> tr(
                    "Code PIN incorrect. Réessayez.",
                    "Incorrect PIN. Please try again."
            );

            case "CARD_BLOCKED" -> tr(
                    "Votre carte est bloquée.",
                    "Your card is blocked."
            );

            case "CARD_EXPIRED" -> tr(
                    "Votre carte a expiré.",
                    "Your card has expired."
            );

            case "CARD_INACTIVE" -> tr(
                    "Cette carte est inactive.",
                    "This card is inactive."
            );

            case "CUSTOMER_INACTIVE" -> tr(
                    "Votre profil bancaire est inactif.",
                    "Your banking profile is inactive."
            );

            case "NO_ACTIVE_ACCOUNTS" -> tr(
                    "Aucun compte bancaire actif.",
                    "No active bank account."
            );

            case "ATM_UNAVAILABLE",
                 "ATM_NOT_FOUND" -> tr(
                    "Ce distributeur est indisponible.",
                    "This ATM is unavailable."
            );

            case "TOO_MANY_REQUESTS" -> tr(
                    "Trop de tentatives. Patientez avant de réessayer.",
                    "Too many attempts. Please wait before retrying."
            );

            case "NETWORK_ERROR" -> tr(
                    "Connexion au serveur impossible. Le résultat de la tentative est incertain.",
                    "Unable to reach the server. The attempt outcome is uncertain."
            );

            case "VALIDATION_ERROR" -> tr(
                    "Informations de carte ou PIN invalides.",
                    "Invalid card information or PIN."
            );

            case "AUTHENTICATION_CANCELLED" -> tr(
                    "Authentification annulée.",
                    "Authentication cancelled."
            );

            case "TOKEN_REVOCATION_UNCONFIRMED" -> tr(
                    "Session locale fermée. La fermeture distante n'a pas pu être confirmée.",
                    "Local session closed. Remote closure could not be confirmed."
            );

            default -> tr(
                    "Authentification impossible.",
                    "Authentication failed."
            );
        };

        setBusy(false);

        showMessage(message, true);
    }

    @FXML
    private void handleCancel() {

        if (busy) {
            return;
        }

        clearPin();

        context.ejectCard();

        try {

            navigation.navigateTo(Screen.WELCOME);

        } catch (IOException exception) {

            cardRejected = true;

            setBusy(false);

            showMessage(tr(
                    "Erreur de navigation.",
                    "Navigation error."
            ), true);
        }
    }
}
