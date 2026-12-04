package com.smartatm.desktop;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.controller.WelcomeController;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.Objects;

public class SmartATMApplication extends Application {

     private WelcomeController welcomeController;

    @Override
    public void start(Stage stage) throws IOException {

        FXMLLoader loader = new FXMLLoader(
                Objects.requireNonNull(
                    getClass().getResource(
                        "/com/smartatm/desktop/views/welcome.fxml"
                    )
                )
        );

        Parent root = loader.load();

        welcomeController = loader.getController();

        Scene scene = new Scene(root, 1200, 800);

        scene.setOnKeyPressed(event -> {

            if (event.getCode() == KeyCode.F11) {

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

        stage.show();
    }

    @Override
    public void stop() {

        if (welcomeController != null) {
            welcomeController.dispose();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
