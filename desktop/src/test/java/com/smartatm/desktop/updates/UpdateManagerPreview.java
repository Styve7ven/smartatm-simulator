package com.smartatm.desktop.updates;

import com.fasterxml.jackson.databind.ObjectMapper;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;

/**
 * Test-only visual launcher. No backend, real installer, network or trusted
 * production key is used. Never compiled into the application JAR.
 */
public final class UpdateManagerPreview {
    private static UpdatePresentation preview;

    private UpdateManagerPreview() {}

    public static void main(String[] args) throws Exception {
        boolean french = args.length == 0 || !"en".equalsIgnoreCase(args[0]);

        // Verify a synthetic manifest using a fresh ephemeral RSA key pair.
        // No package is created or available and the notes clearly state it.
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var key = generator.generateKeyPair();

        var mapper = new ObjectMapper();
        var manifest = mapper.createObjectNode();
        manifest.put("schema", 1);
        manifest.put("product", "smartatm-desktop");
        manifest.put("platform", "windows");
        manifest.put("architecture", "x64");
        manifest.put("version", "1.0.2");
        manifest.put("filename", "SmartATM-1.0.2.msi");
        manifest.put("size_bytes", 88473600);
        manifest.put("sha256", "0".repeat(64));
        manifest.putObject("notes")
                .put("fr", "Aperçu graphique uniquement. Aucun installateur réel.\n\n"
                        + "• Amélioration de la stabilité des sessions.\n"
                        + "• Optimisation de l’affichage des transactions.\n"
                        + "• Corrections de l’interface.")
                .put("en", "Visual preview only. No real installer.\n\n"
                        + "• Improved session stability.\n"
                        + "• Optimized transaction views.\n"
                        + "• Interface fixes.");
        byte[] raw = mapper.writeValueAsString(manifest).getBytes(StandardCharsets.UTF_8);
        var signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(key.getPrivate());
        signer.update(raw);
        var envelope = mapper.createObjectNode();
        envelope.put("success", true);
        envelope.put("code", "SUCCESS");
        envelope.putObject("data").putObject("release")
                .put("manifest_base64", Base64.getEncoder().encodeToString(raw))
                .put("signature_base64", Base64.getEncoder().encodeToString(signer.sign()));
        var release = new ReleaseVerifier(key.getPublic())
                .verifyResponse(mapper.writeValueAsBytes(envelope)).orElseThrow();
        preview = UpdatePresentation.from("1.0.1", UpdateCheckResult.available(release), french).orElseThrow();

        Application.launch(PreviewApplication.class, args);
    }

    public static final class PreviewApplication extends Application {
        @Override
        public void start(Stage stage) throws Exception {
            String title = preview.french() ? "Aperçu de test" : "Test preview";
            var label = new Label(title);
            label.getStyleClass().add("heading-md");
            var scene = new Scene(new StackPane(label), 900, 650);
            scene.getStylesheets().add(UpdateManagerPreview.class
                    .getResource("/com/smartatm/desktop/css/smartatm.css").toExternalForm());
            stage.setTitle("SmartATM - " + title);
            stage.setScene(scene);
            stage.show();

            var dialog = UpdateManagerDialog.create(stage, preview);
            dialog.setTitle("SmartATM Update Manager - " + title);
            dialog.setOnHidden(event -> {
                stage.close();
                Platform.exit();
            });
            dialog.show();
        }
    }
}
