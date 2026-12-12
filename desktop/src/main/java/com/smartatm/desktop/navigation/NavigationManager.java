/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.navigation;

import com.smartatm.desktop.context.ApplicationContext;

import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.util.Duration;

import com.smartatm.desktop.session.SessionSnapshot;
import com.smartatm.desktop.session.SessionTerminationReason;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.net.URL;
import java.util.Objects;

/**
 *
 * @author styve-ndabo
 */
public final class NavigationManager {

    private final Scene scene;

    private final ApplicationContext context;

    private boolean sessionEnding;

    private Screen currentScreen;

    private Object currentController;

    private FadeTransition transition;

    public NavigationManager(
            Scene scene,
            ApplicationContext context
    ) {

        this.scene = Objects.requireNonNull(scene);

        this.context = Objects.requireNonNull(context);
    }

    public void navigateTo(Screen screen)
            throws IOException {

        if (!Platform.isFxApplicationThread()) {

            throw new IllegalStateException(
                    "Navigation must run on the JavaFX thread."
            );
        }

        Objects.requireNonNull(screen);

        validateAccess(screen);

        URL resource = getClass().getResource(
                screen.getResourcePath()
        );

        if (resource == null) {

            throw new IOException(
                    "FXML resource not found: "
                    + screen.getResourcePath()
            );
        }

        FXMLLoader loader = new FXMLLoader(resource);

        Parent nextRoot = loader.load();

        Object nextController = loader.getController();

        if (nextController
                instanceof ScreenController controller) {

            controller.configure(context, this);
        }

        stopTransition();

        if (currentController
                instanceof ScreenController controller) {

            controller.onExit();
        }

        scene.setRoot(nextRoot);

        currentScreen = screen;

        currentController = nextController;

        if (nextController
                instanceof ScreenController controller) {

            controller.onEnter();
        }

        playTransition(nextRoot);
    }

    private void validateAccess(Screen screen) {
        if (context.getApplicationShutdownManager()
                .isShuttingDown()) {

            throw new IllegalStateException(
                    "Application shutdown in progress."
            );
        }

        if (sessionEnding
                || context.getSessionLifecycleManager()
                        .isTerminating()) {

            throw new IllegalStateException(
                    "Session termination in progress."
            );
        }

        if (screen == Screen.PIN_ENTRY
                && context.getSelectedCard().isEmpty()) {

            throw new IllegalStateException(
                    "No card selected."
            );
        }

        if (screen.requiresAuthentication()) {

            context.getSessionManager()
                    .requireSession();
        }
    }

    private void playTransition(Parent root) {

        root.setOpacity(0);

        transition = new FadeTransition(
                Duration.millis(220),
                root
        );

        transition.setFromValue(0);
        transition.setToValue(1);

        transition.play();
    }

    private void stopTransition() {

        if (transition != null) {

            transition.stop();

            transition = null;
        }
    }

    public Screen getCurrentScreen() {
        return currentScreen;
    }

    public Object getCurrentController() {
        return currentController;
    }

    public void dispose() {

        stopTransition();

        if (currentController
                instanceof ScreenController controller) {

            controller.onExit();
        }

        currentController = null;

        currentScreen = null;
    }

    public void terminateSession(
        SessionTerminationReason reason
    ) {

        if (!Platform.isFxApplicationThread()) {

            throw new IllegalStateException(
                    "Session termination must run on the JavaFX thread."
            );
        }

        Objects.requireNonNull(reason);

        if (sessionEnding
                || !isProtectedScreen()
                || context.getApplicationShutdownManager()
                        .isShuttingDown()) {

            return;
        }

        sessionEnding = true;

        // Stop the current controller and its handlers.
        dispose();

        // Remove all banking information from the scene.
        showSessionEndingScreen(reason);

        context.getSessionLifecycleManager()
                .terminate(reason)
                .whenComplete((result, error) -> {

                    Platform.runLater(() -> {

                        if (context.getApplicationShutdownManager()
                                .isShuttingDown()) {

                            return;
                        }

                        sessionEnding = false;

                        try {

                            navigateTo(Screen.WELCOME);

                        } catch (IOException
                                | RuntimeException exception) {

                            sessionEnding = true;

                            showSessionRecoveryScreen();
                        }
                    });
                });
    }

    private String tr(String fr, String en) {
        return context.getLanguageManager()
                .translate(fr, en);
    }

    private String terminationMessage(
            SessionTerminationReason reason
    ) {

        return switch (reason) {

            case SESSION_EXPIRED -> tr(
                    "Votre session a expiré.",
                    "Your session has expired."
            );

            case INACTIVITY_TIMEOUT -> tr(
                    "Session terminée pour inactivité.",
                    "Session ended due to inactivity."
            );

            case SESSION_INVALID, SECURITY_ERROR -> tr(
                    "Votre session n'est plus valide.",
                    "Your session is no longer valid."
            );

            case CARD_EJECTED -> tr(
                    "Éjection de votre carte...",
                    "Ejecting your card..."
            );

            default -> tr(
                    "Déconnexion en cours...",
                    "Signing out..."
            );
        };
    }

    private void showSessionEndingScreen(
        SessionTerminationReason reason
    ) {

        Label title = new Label("SMART BANK");

        title.getStyleClass().add(
                "shutdown-title"
        );

        ProgressIndicator progress =
                new ProgressIndicator();

        progress.setMaxSize(48, 48);

        Label message = new Label(
                terminationMessage(reason)
        );

        message.getStyleClass().add(
                "shutdown-message"
        );

        Label description = new Label(tr(
                "Veuillez patienter quelques instants.",
                "Please wait a moment."
        ));

        description.getStyleClass().add(
                "shutdown-description"
        );

        VBox content = new VBox(
                24,
                title,
                progress,
                message,
                description
        );

        content.setAlignment(Pos.CENTER);

        StackPane root = new StackPane(content);

        root.getStyleClass().add(
                "shutdown-root"
        );

        root.getStylesheets().add(
                getClass().getResource(
                        "/com/smartatm/desktop/css/smartatm.css"
                ).toExternalForm()
        );

        scene.setRoot(root);
    }

    private void showSessionRecoveryScreen() {
        Label title = new Label("SMART BANK");

        title.getStyleClass().add(
                "shutdown-title"
        );

        Label message = new Label(tr(
                "Session fermée.",
                "Session closed."
        ));

        message.getStyleClass().add(
                "shutdown-message"
        );

        Label description = new Label(tr(
                "Veuillez redémarrer l'application.",
                "Please restart the application."
        ));

        description.getStyleClass().add(
                "shutdown-description"
        );

        VBox content = new VBox(
                24,
                title,
                message,
                description
        );

        content.setAlignment(Pos.CENTER);

        StackPane root = new StackPane(content);

        root.getStyleClass().add(
                "shutdown-root"
        );

        root.getStylesheets().add(
                getClass().getResource(
                        "/com/smartatm/desktop/css/smartatm.css"
                ).toExternalForm()
        );

        scene.setRoot(root);
    }

    public boolean isProtectedScreen() {
        return currentScreen != null
                && currentScreen.requiresAuthentication();
    }

    public boolean isSessionEnding() {
        return sessionEnding;
    }

    public void publishSessionUpdate(
            SessionSnapshot snapshot
    ) {

        if (!Platform.isFxApplicationThread()) {

            throw new IllegalStateException(
                    "Session updates must run on the JavaFX thread."
            );
        }

        if (sessionEnding || !isProtectedScreen()) {

            return;
        }

        if (currentController
                instanceof ScreenController controller) {

            controller.onSessionUpdate(snapshot);
        }
    }
}
