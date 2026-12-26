/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.controller;

/**
 *
 * @author styve-ndabo
 */

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.updates.UpdateCheckResult;
import com.smartatm.desktop.updates.UpdateDownloader;
import com.smartatm.desktop.updates.UpdateManagerDialog;
import com.smartatm.desktop.updates.InstallerHandoff;
import javafx.event.Event;
import javafx.stage.WindowEvent;
import com.smartatm.desktop.updates.UpdatePresentation;
import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.i18n.Language;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.Screen;
import com.smartatm.desktop.navigation.ScreenController;
import java.io.IOException;
import com.smartatm.desktop.service.HealthService;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.paint.Color;
import javafx.util.Duration;

import org.kordamp.ikonli.javafx.FontIcon;

/**
  Ce contrôleur gère quatre fonctionnalités :
    - Vérification périodique de la disponibilité du backend.
    - Activation ou désactivation du bouton d'insertion de carte.
    - Animation de la carte bancaire.
    - Changement de langue français/anglais.
    *
 * @author styve-ndabo
 */

public class WelcomeController
        implements ScreenController {

    private ApplicationContext context;

    private NavigationManager navigation;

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

        disposed = false;

        if (context.getLanguageManager().isFrench()) {
            handleFrench();
        } else {
            handleEnglish();
        }

        startCardAnimation();
        startHealthMonitoring();
        startUpdateMonitoring();
    }

    @Override
    public void onExit() {
        dispose();
    }

    @FXML private Label connectionLabel;
    @FXML private Label terminalLabel;
    @FXML private Label versionLabel;
    @FXML private Label updateStatusLabel;
    @FXML private Button updateDetailsButton;

    @FXML private Label welcomeTitle;
    @FXML private Label welcomeSubtitle;
    @FXML private Label instructionLabel;

    @FXML private FontIcon connectionIcon;
    @FXML private FontIcon cardIcon;

    @FXML private Button insertCardButton;
    @FXML private Button frenchButton;
    @FXML private Button englishButton;

    private final HealthService healthService =
            new HealthService();

    private Timeline healthTimeline;
    private Timeline updateTimeline;
    private UpdateCheckResult updateResult;
    private Dialog<ButtonType> updateDialog;
    private boolean updateChecking;
    private long updateGeneration;
    private TranslateTransition cardAnimation;

    private boolean online = false;
    private boolean checking = false;
    private boolean french = true;
    private boolean disposed = false;

    @FXML
    public void initialize() {

        terminalLabel.setText(AppConfig.TERMINAL_ID);

        versionLabel.setText(
                "v" + AppConfig.APP_VERSION
        );

    }

    private void startUpdateMonitoring() {
        checkForUpdate();
        updateTimeline = new Timeline(new KeyFrame(Duration.seconds(60),
                event -> checkForUpdate()));
        updateTimeline.setCycleCount(Animation.INDEFINITE);
        updateTimeline.play();
    }

    private void checkForUpdate() {
        if (disposed || updateChecking || (updateDialog != null && updateDialog.isShowing())) return;
        updateChecking = true;
        long generation = updateGeneration;
        context.getUpdateChecker().check().whenComplete((result, error) -> {
            Platform.runLater(() -> {
                if (disposed || generation != updateGeneration) return;
                updateChecking = false;
                updateResult = error == null && result != null
                        ? result
                        : UpdateCheckResult.of(UpdateCheckResult.Status.UNAVAILABLE);
                refreshUpdateStatus();
            });
        });
    }

    private void refreshUpdateStatus() {
        boolean available = updateResult != null &&
                updateResult.status() == UpdateCheckResult.Status.AVAILABLE;
        updateDetailsButton.setVisible(available);
        updateDetailsButton.setManaged(available);
        updateDetailsButton.setText(french ? "Détails" : "Details");

        if (updateResult == null || updateResult.status()
                == UpdateCheckResult.Status.UNSUPPORTED_PLATFORM) {
            updateStatusLabel.setVisible(false);
            updateStatusLabel.setManaged(false);
            return;
        }
        String message = switch (updateResult.status()) {
            case AVAILABLE -> (french ? "Mise à jour disponible : v" : "Update available: v")
                    + updateResult.release().version();
            case UP_TO_DATE -> french ? "Version à jour" : "Up to date";
            case NOT_CONFIGURED -> french ? "Mises à jour non configurées" : "Updates not configured";
            case UNAVAILABLE -> french ? "Vérification indisponible" : "Update check unavailable";
            case UNSUPPORTED_PLATFORM -> "";
        };
        updateStatusLabel.setText(message);
        updateStatusLabel.setVisible(true);
        updateStatusLabel.setManaged(true);
    }

    private boolean canInstallUpdate() {
        return !disposed && navigation.getCurrentScreen() == Screen.WELCOME
                && !navigation.isSessionEnding()
                && context.getSelectedCard().isEmpty()
                && context.getSessionManager().current().isEmpty()
                && !context.getApplicationShutdownManager().isShuttingDown()
                && !context.getSessionLifecycleManager().isTerminating();
    }

    @FXML
    private void handleUpdateDetails() {
        if (!canInstallUpdate() || (updateDialog != null && updateDialog.isShowing())) {
            return;
        }

        var presentation = UpdatePresentation.from(AppConfig.APP_VERSION, updateResult, french);
        if (presentation.isEmpty()) return;

        try {
            var owner = updateDetailsButton.getScene().getWindow();
            var action = InstallerHandoff.forApplication(presentation.get().installedVersion())
                    .map(handoff -> new UpdateManagerDialog.InstallAction(
                            this::canInstallUpdate, handoff::prepare, () -> {
                                if (!canInstallUpdate()) throw new IllegalStateException("Installation not allowed");
                                // Trigger the existing stage close handler, not Platform.exit directly.
                                Event.fireEvent(owner, new WindowEvent(owner, WindowEvent.WINDOW_CLOSE_REQUEST));
                                if (navigation.getCurrentScreen() != null) {
                                    throw new IllegalStateException("Application did not start secure shutdown");
                                }
                            }, false)).orElse(null);
            var dialog = UpdateManagerDialog.create(owner, presentation.get(),
                    new UpdateDownloader(AppConfig.API_BASE_URL, presentation.get().installedVersion()), action);
            updateDialog = dialog;
            dialog.setOnHidden(event -> {
                if (updateDialog == dialog) {
                    updateDialog = null;
                }
            });
            dialog.show();
        } catch (IOException | RuntimeException error) {
            closeUpdateDialog();
            updateStatusLabel.setText(french ? "Détails indisponibles" : "Details unavailable");
        }
    }

    private void closeUpdateDialog() {
        var dialog = updateDialog;
        updateDialog = null;
        if (dialog != null) dialog.close();
    }

    private void startCardAnimation() {

        cardAnimation = new TranslateTransition(
                Duration.millis(1400),
                cardIcon
        );

        cardAnimation.setFromY(5);
        cardAnimation.setToY(-8);
        cardAnimation.setAutoReverse(true);

        cardAnimation.setCycleCount(
                Animation.INDEFINITE
        );

        cardAnimation.play();
    }

    private void startHealthMonitoring() {

        checkConnection();

        healthTimeline = new Timeline(
                new KeyFrame(
                    Duration.seconds(
                        AppConfig.HEALTH_CHECK_INTERVAL
                    ),
                    event -> checkConnection()
                )
        );

        healthTimeline.setCycleCount(
                Animation.INDEFINITE
        );

        healthTimeline.play();
    }

    private void checkConnection() {

        if (checking || disposed) {
            return;
        }

        checking = true;

        healthService.checkHealth()
                .whenComplete((response, error) -> {

                    Platform.runLater(() -> {

                        checking = false;

                        if (disposed) {
                            return;
                        }

                        online = error == null
                                && response != null
                                && response.isOnline();

                        updateConnectionStatus();
                    });
                });
    }

     private void updateConnectionStatus() {

        connectionLabel.getStyleClass().removeAll(
                "status-online",
                "status-offline",
                "status-checking"
        );

        if (online) {

            connectionLabel.setText(
                    french ? "En ligne" : "Online"
            );

            connectionLabel.getStyleClass()
                    .add("status-online");

            connectionIcon.setIconLiteral(
                    "mdi2w-wifi"
            );

            connectionIcon.setIconColor(
                    Color.web("#4ADE80")
            );

        } else {

            connectionLabel.setText(
                    french ? "Hors ligne" : "Offline"
            );

            connectionLabel.getStyleClass()
                    .add("status-offline");

            connectionIcon.setIconLiteral(
                    "mdi2w-wifi-off"
            );

            connectionIcon.setIconColor(
                    Color.web("#F87171")
            );
        }

        insertCardButton.setDisable(!online);
    }

     @FXML
    private void handleInsertCard() {

        if (!online || disposed) {
            return;
        }

        try {

            context.ejectCard();

            navigation.navigateTo(
                    Screen.CARD_SELECTION
            );

        } catch (IOException exception) {

            Alert alert = new Alert(
                    Alert.AlertType.ERROR
            );

            alert.setTitle("SmartATM");

            alert.setHeaderText(
                    french
                        ? "Erreur de navigation"
                        : "Navigation error"
            );

            alert.showAndWait();
        }
    }

    @FXML
    private void handleFrench() {

        french = true;

        if (context != null) {

            context.getLanguageManager()
                    .setLanguage(Language.FRENCH);
        }

        welcomeTitle.setText(
                "Bienvenue chez Smart Bank"
        );

        welcomeSubtitle.setText(
                "Votre banque, à portée de main."
        );

        instructionLabel.setText(
                "Veuillez insérer votre carte bancaire pour commencer."
        );

        insertCardButton.setText(
                "Insérer ma carte"
        );

        updateLanguageButtons();
        refreshLocalizedStatus();
        refreshUpdateStatus();
    }


     @FXML
    private void handleEnglish() {

        french = false;

        if (context != null) {

            context.getLanguageManager()
                    .setLanguage(Language.ENGLISH);
        }

        welcomeTitle.setText(
                "Welcome to Smart Bank"
        );

        welcomeSubtitle.setText(
                "Your bank, at your fingertips."
        );

        instructionLabel.setText(
                "Please insert your bank card to get started."
        );

        insertCardButton.setText(
                "Insert my card"
        );

        updateLanguageButtons();
        refreshLocalizedStatus();
        refreshUpdateStatus();
    }

    private void updateLanguageButtons() {

        frenchButton.getStyleClass().remove(
                "button-language-active"
        );

        englishButton.getStyleClass().remove(
                "button-language-active"
        );

        Button activeButton = french
                ? frenchButton
                : englishButton;

        activeButton.getStyleClass().add(
                "button-language-active"
        );
    }

    private void refreshLocalizedStatus() {

        if (checking && connectionLabel
                .getStyleClass()
                .contains("status-checking")) {

            connectionLabel.setText(
                french ? "Connexion..." : "Connecting..."
            );

        } else {
            updateConnectionStatus();
        }
    }

    public void dispose() {

        disposed = true;
        updateGeneration++;
        updateChecking = false;
        closeUpdateDialog();

        if (updateTimeline != null) {
            updateTimeline.stop();
        }

        if (healthTimeline != null) {
            healthTimeline.stop();
        }

        if (cardAnimation != null) {
            cardAnimation.stop();
        }
    }
}
