package com.smartatm.desktop.updates;

import com.smartatm.desktop.controller.UpdateManagerController;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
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
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.Objects;

/** Owned dialog with explicit download and installation actions. */
public final class UpdateManagerDialog {

    private UpdateManagerDialog() {}

    @FunctionalInterface
    public interface PrepareInstallation {
        InstallerHandoff.Pending prepare(Path packagePath, ReleaseInfo release)
                throws IOException, InterruptedException;
    }

    public record InstallAction(BooleanSupplier allowed, PrepareInstallation prepare,
                                Runnable requestShutdown, boolean simulation) {
        public InstallAction {
            Objects.requireNonNull(allowed);
            Objects.requireNonNull(prepare);
            Objects.requireNonNull(requestShutdown);
        }
    }

    /** The preview and unsupported installations remain download-only by default. */
    public static Dialog<ButtonType> create(Window owner, UpdatePresentation presentation,
                                             UpdateDownloader downloader) throws IOException {
        return create(owner, presentation, downloader, null);
    }

    public static Dialog<ButtonType> create(Window owner, UpdatePresentation presentation,
                                             UpdateDownloader downloader, InstallAction install)
            throws IOException {
        Objects.requireNonNull(owner);
        Objects.requireNonNull(presentation);
        Objects.requireNonNull(downloader);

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
        Transfer transfer = new Transfer(presentation, downloader, controller, laterButton, downloadButton, install);
        downloadButton.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume(); // The download action must never close the dialog.
            transfer.activate();
        });
        // Independent of the owner's setOnHidden handler.
        dialog.showingProperty().addListener((observable, wasShowing, showing) -> {
            if (!showing) transfer.dispose();
        });
        dialog.setOnShown(event -> {
            constrainWindow(pane);
            laterButton.requestFocus();
        });

        return dialog;
    }

    /** Owns one transfer at a time and releases its temporary package on close. */
    private static final class Transfer {
        private static final System.Logger LOG = System.getLogger(Transfer.class.getName());
        private final UpdatePresentation presentation;
        private final UpdateDownloader downloader;
        private final UpdateManagerController view;
        private final Button later;
        private final Button download;
        private final InstallAction install;
        private Thread worker;
        private volatile boolean disposed;
        private UpdateDownloader.VerifiedPackage verified;
        private InstallerHandoff.Pending pending;

        Transfer(UpdatePresentation presentation, UpdateDownloader downloader,
                 UpdateManagerController view, Button later, Button download, InstallAction install) {
            this.presentation = presentation;
            this.downloader = downloader;
            this.view = view;
            this.later = later;
            this.download = download;
            this.install = install;
        }

        void activate() {
            if (disposed || worker != null) return;
            if (verified == null) start();
            else confirmInstallation();
        }

        private boolean canInstall() {
            return install != null && install.allowed().getAsBoolean();
        }

        private String installLabel() {
            return presentation.french() ? "Installer et fermer" : "Install and close";
        }

        void start() {
            if (disposed || worker != null || verified != null) return;
            download.setDisable(true);
            later.setText(presentation.french() ? "Annuler" : "Cancel");
            view.showProgress(presentation, new UpdateDownloader.Progress(
                    UpdateDownloader.Stage.CONNECTING, 0, presentation.release().sizeBytes()));
            worker = new Thread(this::run, "smartatm-update-download");
            // Normal closure interrupts the worker; let it finish cleanup before JVM exit.
            worker.setDaemon(false);
            worker.start();
        }

        private void run() {
            try {
                var result = downloader.download(presentation.release(),
                        progress -> onFx(() -> view.showProgress(presentation, progress)));
                synchronized (this) {
                    if (disposed) {
                        delete(result);
                        return;
                    }
                    verified = result;
                }
                onFx(() -> {
                    worker = null;
                    boolean enabled = canInstall();
                    view.showVerified(presentation, result, enabled);
                    later.setText(presentation.french() ? "Fermer" : "Close");
                    download.setText(enabled ? installLabel() : presentation.downloadLabel());
                    download.setDisable(!enabled);
                });
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                onFx(() -> failed(UpdateDownloader.Failure.IO));
            } catch (UpdateDownloader.DownloadException error) {
                onFx(() -> failed(error.failure()));
            } catch (IOException | RuntimeException error) {
                onFx(() -> failed(UpdateDownloader.Failure.IO));
            }
        }

        private void confirmInstallation() {
            if (!canInstall() || verified == null) return;
            boolean fr = presentation.french();
            ButtonType confirm = new ButtonType(installLabel(), ButtonBar.ButtonData.OK_DONE);
            ButtonType cancel = new ButtonType(fr ? "Annuler" : "Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
            Alert prompt = new Alert(Alert.AlertType.CONFIRMATION,
                    install.simulation()
                            ? (fr ? "Simulation uniquement. Aucun MSI ne sera exécuté." : "Simulation only. No MSI will run.")
                            : (fr ? "SmartATM va se fermer avant l'ouverture de Windows Installer. Aucun redémarrage automatique. Journaux : %LOCALAPPDATA%/SmartATM-UpdateManager/updates."
                                  : "SmartATM will close before Windows Installer opens. No automatic restart. Logs: %LOCALAPPDATA%/SmartATM-UpdateManager/updates."),
                    confirm, cancel);
            prompt.initOwner(download.getScene().getWindow());
            prompt.setTitle("SmartATM Update Manager");
            prompt.getDialogPane().getStylesheets().addAll(
                    download.getScene().getRoot().getStylesheets());
            prompt.getDialogPane().getStyleClass().add("update-manager-confirmation");
            prompt.setHeaderText(fr ? "Confirmer l'installation" : "Confirm installation");
            Button cancelButton = (Button) prompt.getDialogPane().lookupButton(cancel);
            Button confirmButton = (Button) prompt.getDialogPane().lookupButton(confirm);
            confirmButton.getStyleClass().add("button-primary");
            confirmButton.setDefaultButton(false);
            cancelButton.getStyleClass().add("update-later-button");
            cancelButton.setDefaultButton(true);
            prompt.setOnShown(event -> cancelButton.requestFocus());
            if (prompt.showAndWait().orElse(cancel) != confirm || disposed || !canInstall()) return;

            download.setDisable(true);
            later.setText(fr ? "Annuler" : "Cancel");
            view.showInstallPreparation(presentation);
            Path source = verified.path();
            worker = new Thread(() -> prepareInstallation(source), "smartatm-update-install");
            worker.setDaemon(false);
            worker.start();
        }

        private void prepareInstallation(Path source) {
            try {
                var candidate = install.prepare().prepare(source, presentation.release());
                synchronized (this) {
                    if (disposed) {
                        candidate.cancel();
                        return;
                    }
                    pending = candidate;
                }
                onFx(() -> authorizeInstallation(candidate));
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                onFx(this::installationFailed);
            } catch (IOException | RuntimeException error) {
                LOG.log(System.Logger.Level.WARNING, "Installer preparation failed", error);
                onFx(this::installationFailed);
            }
        }

        private void authorizeInstallation(InstallerHandoff.Pending candidate) {
            worker = null;
            synchronized (this) {
                // The independent staged copy now belongs to the helper, not dispose().
                pending = null;
            }
            try {
                if (disposed || !canInstall()) throw new IOException("Installation no longer allowed");
                candidate.authorize();
                install.requestShutdown().run(); // Reuse existing secure application close.
            } catch (IOException | RuntimeException error) {
                candidate.cancel();
                LOG.log(System.Logger.Level.WARNING, "Installer handoff cancelled", error);
                if (!disposed) installationFailed();
            }
        }

        private void installationFailed() {
            worker = null;
            view.showInstallFailure(presentation);
            later.setText(presentation.french() ? "Fermer" : "Close");
            download.setText(presentation.french() ? "Réessayer" : "Retry");
            download.setDisable(!canInstall());
        }

        private void failed(UpdateDownloader.Failure failure) {
            worker = null;
            view.showFailure(presentation, failure);
            later.setText(presentation.laterLabel());
            download.setText(presentation.french() ? "Réessayer" : "Retry");
            download.setDisable(false);
        }

        private void onFx(Runnable action) {
            if (!disposed) Platform.runLater(() -> {
                if (!disposed) action.run();
            });
        }

        void dispose() {
            UpdateDownloader.VerifiedPackage result;
            InstallerHandoff.Pending candidate;
            synchronized (this) {
                disposed = true;
                if (worker != null) worker.interrupt();
                result = verified;
                verified = null;
                candidate = pending;
                pending = null;
            }
            if (candidate != null) candidate.cancel();
            downloader.close();
            if (result != null) delete(result);
        }

        private static void delete(UpdateDownloader.VerifiedPackage result) {
            try {
                result.close();
            } catch (IOException error) {
                LOG.log(System.Logger.Level.WARNING, "Unable to remove temporary update package", error);
            }
        }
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
