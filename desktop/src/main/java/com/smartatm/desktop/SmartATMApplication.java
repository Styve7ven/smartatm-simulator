package com.smartatm.desktop;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.Screen;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;

import java.io.IOException;

public class SmartATMApplication extends Application {

    private ApplicationContext context;

    private NavigationManager navigation;

    private Timeline sessionMonitorTimeline;

    private boolean closing;

    @Override
    public void start(Stage stage) throws IOException {

        context = new ApplicationContext();

        Scene scene = new Scene(
                new StackPane(),
                1200,
                800
        );

        navigation = new NavigationManager(
                scene,
                context
        );

        scene.setOnKeyPressed(event -> {

            if (!closing
                    && event.getCode() == KeyCode.F11) {

                stage.setFullScreen(
                        !stage.isFullScreen()
                );
            }
        });

        stage.setTitle(AppConfig.APP_NAME);

        stage.setMinWidth(900);
        stage.setMinHeight(650);

        stage.setScene(scene);

        stage.setMaximized(true);

        stage.setFullScreenExitHint(
                "Appuyez sur Echap pour quitter le plein écran"
        );

        stage.setOnCloseRequest(event -> {

            event.consume();

            requestShutdown(stage);
        });

        navigation.navigateTo(Screen.WELCOME);

        stage.show();

        startSessionMonitoring();
    }

    private void requestShutdown(Stage stage) {

        if (closing) {

            return;
        }

        closing = true;

        stopSessionMonitoring();

        // Stop screen-specific timers and event handlers.

        navigation.dispose();

        // Replace the banking interface immediately.

        showShutdownScreen(stage.getScene());

        context.getApplicationShutdownManager()
                .shutdown()
                .whenComplete((ignored, error) -> {

                    Platform.runLater(() -> {

                        context.ejectCard();

                        context.getSessionManager().clear();

                        Platform.exit();
                    });
                });
    }

    private void showShutdownScreen(Scene scene) {

        boolean french =
                context.getLanguageManager().isFrench();

        Label title = new Label("SMART BANK");

        title.getStyleClass().add(
                "shutdown-title"
        );

        ProgressIndicator progress =
                new ProgressIndicator();

        progress.setMaxSize(48, 48);

        Label message = new Label(
                french
                        ? "Fermeture sécurisée en cours..."
                        : "Secure shutdown in progress..."
        );

        message.getStyleClass().add(
                "shutdown-message"
        );

        Label description = new Label(
                french
                        ? "Veuillez patienter quelques instants."
                        : "Please wait a moment."
        );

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

    @Override
    public void stop() {

        stopSessionMonitoring();

        if (navigation != null) {

            navigation.dispose();
        }

        if (context != null) {

            context.getApplicationShutdownManager()
                    .shutdown();

            context.ejectCard();

            context.getSessionManager().clear();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }

    private void startSessionMonitoring() {
        var monitor = context.getSessionMonitor();

        monitor.start();

        sessionMonitorTimeline = new Timeline(

                new KeyFrame(

                        Duration.millis(
                                AppConfig.SESSION_MONITOR_INTERVAL
                                        .toMillis()
                        ),

                        event -> {

                            if (closing
                                    || navigation.isSessionEnding()
                                    || context.getSessionLifecycleManager()
                                            .isTerminating()
                                    || context.getApplicationShutdownManager()
                                            .isShuttingDown()) {

                                return;
                            }

                            monitor.tick(
                                    navigation.isProtectedScreen(),
                                    navigation::publishSessionUpdate,
                                    navigation::terminateSession
                            );
                        }
                )
        );

        sessionMonitorTimeline.setCycleCount(
                Timeline.INDEFINITE
        );

        sessionMonitorTimeline.play();
    }

    private void stopSessionMonitoring() {
        if (sessionMonitorTimeline != null) {

            sessionMonitorTimeline.stop();

            sessionMonitorTimeline = null;
        }

        if (context != null) {

            context.getSessionMonitor().stop();
        }
    }
}
