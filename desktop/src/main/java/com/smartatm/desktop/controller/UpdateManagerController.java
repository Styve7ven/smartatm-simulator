/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.updates.UpdatePresentation;
import com.smartatm.desktop.updates.UpdateDownloader;
import javafx.scene.control.Tooltip;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;

/**
 *
 * @author styve-ndabo
 */

/** Displays localized progress; no network or installation work on the FX thread. */
public final class UpdateManagerController {
    @FXML private Label titleLabel;
    @FXML private Label installedLabel;
    @FXML private Label installedVersionLabel;
    @FXML private Label availableLabel;
    @FXML private Label availableVersionLabel;
    @FXML private Label packageLabel;
    @FXML private Label packageNameLabel;
    @FXML private Label packageSizeLabel;
    @FXML private Label verificationLabel;
    @FXML private Label notesLabel;
    @FXML private TextArea notesArea;
    @FXML private Label statusLabel;
    @FXML private Label progressLabel;
    @FXML private ProgressBar progressBar;

    public void showDetails(UpdatePresentation presentation) {
        titleLabel.setText(presentation.title());
        installedLabel.setText(presentation.installedLabel());
        installedVersionLabel.setText("v" + presentation.installedVersion());
        availableLabel.setText(presentation.availableLabel());
        availableVersionLabel.setText("v" + presentation.release().version());
        packageLabel.setText(presentation.packageLabel());
        packageNameLabel.setText(presentation.release().filename());
        packageSizeLabel.setText(presentation.formattedSize() + "   |   Windows x64");
        verificationLabel.setText(presentation.verificationLabel());
        notesLabel.setText(presentation.notesLabel());
        // Treat signed release notes as plain text, never as HTML or code.
        notesArea.setText(presentation.notes());
        notesArea.setAccessibleText(presentation.notesLabel());
        notesArea.positionCaret(0);
        statusLabel.setText(presentation.status());
        progressLabel.setText("0 %");
        progressBar.setProgress(0);
    }

    public void showProgress(UpdatePresentation presentation, UpdateDownloader.Progress progress) {
        boolean fr = presentation.french();
        long percent = Math.min(100, progress.received() * 100 / progress.total());
        progressBar.setProgress((double) progress.received() / progress.total());
        progressLabel.setText(percent + " %");
        statusLabel.setText(switch (progress.stage()) {
            case CONNECTING -> fr ? "Connexion au serveur de mises à jour..." : "Connecting to the update server...";
            case DOWNLOADING -> (fr ? "Téléchargement : " : "Downloading: ")
                    + presentation.formattedSize(progress.received())
                    + " / " + presentation.formattedSize(progress.total());
            case VERIFYING -> fr ? "Vérification du fichier (taille et SHA-256)..." : "Verifying file (size and SHA-256)...";
        });
        statusLabel.setTooltip(null);
    }

    public void showVerified(UpdatePresentation presentation, UpdateDownloader.VerifiedPackage downloaded,
                             boolean canInstall) {
        progressBar.setProgress(1);
        progressLabel.setText("100 %");
        statusLabel.setText(canInstall
                ? (presentation.french() ? "SHA-256 conforme. Prêt à installer." : "SHA-256 verified. Ready to install.")
                : (presentation.french() ? "SHA-256 conforme. Installation indisponible." : "SHA-256 verified. Installation unavailable."));
        // The temporary file stays available for inspection until the dialog closes.
        statusLabel.setTooltip(new Tooltip(downloaded.path().toString()));
    }

    public void showInstallPreparation(UpdatePresentation presentation) {
        statusLabel.setText(presentation.french()
                ? "Préparation et vérification de l'installation..."
                : "Preparing and verifying the installation...");
    }

    public void showInstallFailure(UpdatePresentation presentation) {
        statusLabel.setText(presentation.french()
                ? "Installation non lancée. Réessayez ou fermez."
                : "Installation not started. Retry or close.");
    }

    public void showFailure(UpdatePresentation presentation, UpdateDownloader.Failure failure) {
        progressBar.setProgress(0);
        progressLabel.setText("0 %");
        statusLabel.setTooltip(null);
        boolean fr = presentation.french();
        statusLabel.setText(switch (failure) {
            case RESPONSE -> fr ? "Réponse du serveur refusée." : "Server response rejected.";
            case SIZE -> fr ? "Taille du fichier non conforme." : "File size mismatch.";
            case HASH -> fr ? "SHA-256 incorrect. Paquet rejeté." : "SHA-256 mismatch. Package rejected.";
            case TIMEOUT -> fr ? "Délai de téléchargement dépassé." : "Download timed out.";
            case IO -> fr ? "Erreur réseau ou disque. Réessayez." : "Network or disk error. Please retry.";
            case INVALID_RELEASE -> fr ? "Version ou manifeste non valide." : "Invalid release metadata.";
        });
    }
}
