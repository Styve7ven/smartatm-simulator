package com.smartatm.desktop.updates;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;

/**
 * Test-only visual launcher with real HTTP transfer over loopback.
 * No backend, real installer or production key. Never in the application JAR.
 */
public final class UpdateManagerPreview {
    private static UpdatePresentation preview;
    private static UpdateDownloader downloader;
    private static boolean simulateInstall;
    private static boolean simulateInstallError;

    private UpdateManagerPreview() {}

    public static void main(String[] args) throws Exception {
        boolean french = args.length == 0 || !"en".equalsIgnoreCase(args[0]);

        boolean corrupt = args.length > 1 && "corrupt".equalsIgnoreCase(args[1]);
        simulateInstallError = args.length > 1 && "install-error".equalsIgnoreCase(args[1]);
        simulateInstall = corrupt || simulateInstallError || (args.length > 1 && "install".equalsIgnoreCase(args[1]));
        byte[] fixture = new byte[4 * 1024 * 1024];
        new Random(42).nextBytes(fixture);
        // Sign synthetic metadata with a fresh ephemeral RSA key, not the production key.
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
        manifest.put("size_bytes", fixture.length);
        manifest.put("sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(fixture)));
        manifest.putObject("notes")
                .put("fr", "Test local : octets fictifs, aucun installateur réel.\n\n"
                        + "• Amélioration de la stabilité des sessions.\n"
                        + "• Optimisation de l’affichage des transactions.\n"
                        + "• Corrections de l’interface.")
                .put("en", "Local test: synthetic bytes, no real installer.\n\n"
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

        if (corrupt) fixture[0] ^= 1; // After signing: demonstrate real hash rejection.
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/updates/releases/1.0.2/download", exchange -> {
            try {
                exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
                exchange.sendResponseHeaders(200, fixture.length);
                try (var output = exchange.getResponseBody()) {
                    for (int offset = 0; offset < fixture.length; offset += 65536) {
                        output.write(fixture, offset, Math.min(65536, fixture.length - offset));
                        output.flush();
                        Thread.sleep(80); // Make genuine byte progress visible.
                    }
                }
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // Closing the dialog cancels the request.
            } finally {
                exchange.close();
            }
        });
        server.start();
        downloader = new UpdateDownloader("http://127.0.0.1:" + server.getAddress().getPort()
                + "/api/v1", preview.installedVersion());
        try {
            Application.launch(PreviewApplication.class, args);
        } finally {
            server.stop(0);
        }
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

            var reference = new AtomicReference<Dialog<ButtonType>>();
            UpdateManagerDialog.InstallAction action = simulateInstall
                    ? new UpdateManagerDialog.InstallAction(() -> true,
                            (path, release) -> {
                                UpdateDownloader.verifyFile(path, release);
                                Thread.sleep(600);
                                if (simulateInstallError) throw new IOException("Synthetic helper failure");
                                return new InstallerHandoff.Pending() {
                                    @Override public Path logsDirectory() { return Path.of(System.getProperty("java.io.tmpdir")); }
                                    @Override public void authorize() {
                                        System.out.println("SIMULATION ONLY: installation authorized; no MSI or PowerShell process invoked.");
                                    }
                                    @Override public void cancel() {
                                        System.out.println("SIMULATION ONLY: handoff cancelled.");
                                    }
                                };
                            },
                            () -> reference.get().close(), true)
                    : null;
            var dialog = UpdateManagerDialog.create(stage, preview, downloader, action);
            reference.set(dialog);
            dialog.setTitle("SmartATM Update Manager - " + title);
            dialog.setOnHidden(event -> {
                stage.close();
                Platform.exit();
            });
            dialog.show();
        }
    }
}
