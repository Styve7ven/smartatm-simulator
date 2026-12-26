/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.updates.UpdatePresentation;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;

/**
 *
 * @author styve-ndabo
 */

/** Read-only presentation. No network request, download or installer action. */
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
}
