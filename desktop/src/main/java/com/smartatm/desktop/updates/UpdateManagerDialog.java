package com.smartatm.desktop.updates;

import com.smartatm.desktop.controller.UpdateManagerController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.net.URL;
import java.util.Objects;

/** Owned, non-blocking dialog. Its install action remains disabled in Phase 08.4. */
public final class UpdateManagerDialog {

    private UpdateManagerDialog() {}

    public static Dialog<ButtonType> create(Window owner, UpdatePresentation presentation)
            throws IOException {
        Objects.requireNonNull(owner);
        Objects.requireNonNull(presentation);

        FXMLLoader loader = new FXMLLoader(resource("views/update-manager.fxml"));
        Parent content = loader.load();
        UpdateManagerController controller = loader.getController();
        controller.showDetails(presentation);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle("SmartATM Update Manager");
        dialog.setResizable(true);

        DialogPane pane = dialog.getDialogPane();
        pane.getStylesheets().addAll(
                resource("css/smartatm.css").toExternalForm(),
                resource("css/update-manager.css").toExternalForm()
        );
        pane.getStyleClass().add("update-manager-dialog");
        pane.setPrefWidth(660);
        pane.setMinWidth(560);
        pane.setPrefHeight(590);
        pane.setContent(content);

        ButtonType later = new ButtonType(presentation.laterLabel(), ButtonBar.ButtonData.CANCEL_CLOSE);
        ButtonType download = new ButtonType(presentation.downloadLabel(), ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().addAll(later, download);

        Button laterButton = (Button) pane.lookupButton(later);
        laterButton.getStyleClass().add("update-later-button");
        laterButton.setDefaultButton(true);

        Button downloadButton = (Button) pane.lookupButton(download);
        downloadButton.getStyleClass().add("button-primary");
        downloadButton.setDefaultButton(false);
        downloadButton.setDisable(true); // Enabled only when secure downloading exists.
        dialog.setOnShown(event -> {
            constrainWindow(pane);
            laterButton.requestFocus();
        });

        return dialog;
    }

    /**
     * JavaFX Region minima alone do not prevent the native dialog window from
     * being dragged smaller. Include the button bar, CSS and window chrome.
     */
    private static void constrainWindow(DialogPane pane) {
        pane.applyCss();
        pane.layout();
        if (pane.getScene() != null && pane.getScene().getWindow() instanceof Stage stage) {
            double chromeWidth = Math.max(0, stage.getWidth() - pane.getScene().getWidth());
            double chromeHeight = Math.max(0, stage.getHeight() - pane.getScene().getHeight());
            double contentMinWidth = pane.minWidth(-1);
            double contentMinHeight = pane.minHeight(contentMinWidth);
            double minWidth = Math.ceil(contentMinWidth + chromeWidth);
            double minHeight = Math.ceil(Math.max(530, contentMinHeight) + chromeHeight);

            stage.setMinWidth(minWidth);
            stage.setMinHeight(minHeight);
            if (stage.getWidth() < minWidth) stage.setWidth(minWidth);
            if (stage.getHeight() < minHeight) stage.setHeight(minHeight);
        }
    }

    private static URL resource(String name) throws IOException {
        URL url = UpdateManagerDialog.class.getResource("/com/smartatm/desktop/" + name);
        if (url == null) throw new IOException("Update Manager resource missing");
        return url;
    }
}
