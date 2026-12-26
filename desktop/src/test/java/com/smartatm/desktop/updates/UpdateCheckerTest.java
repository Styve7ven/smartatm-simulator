package com.smartatm.desktop.updates;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartatm.desktop.config.AppConfig;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static com.smartatm.desktop.updates.UpdateCheckResult.Status.*;

class UpdateCheckerTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static KeyPair key;
    private HttpServer server;

    @BeforeAll
    static void signingFixture() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        key = generator.generateKeyPair();
    }

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    private ObjectNode manifest(String version) {
        ObjectNode node = JSON.createObjectNode();
        node.put("schema", 1);
        node.put("product", "smartatm-desktop");
        node.put("platform", "windows");
        node.put("architecture", "x64");
        node.put("version", version);
        node.put("filename", "SmartATM-" + version + ".msi");
        node.put("size_bytes", 1000);
        node.put("sha256", "a".repeat(64));
        node.putObject("notes").put("fr", "Amélioration").put("en", "Improvement");
        return node;
    }

    private byte[] sign(byte[] bytes) throws Exception {
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key.getPrivate());
        signature.update(bytes);
        return signature.sign();
    }

    private byte[] envelope(byte[] bytes, byte[] signature) throws Exception {
        ObjectNode data = JSON.createObjectNode();
        data.put("success", true);
        data.put("code", "SUCCESS");
        data.putObject("data").putObject("release")
                .put("manifest_base64", Base64.getEncoder().encodeToString(bytes))
                .put("signature_base64", Base64.getEncoder().encodeToString(signature));
        return JSON.writeValueAsBytes(data);
    }

    private byte[] signed(ObjectNode manifest) throws Exception {
        byte[] raw = JSON.writeValueAsBytes(manifest);
        return envelope(raw, sign(raw));
    }

    private String serve(int status, byte[] body, AtomicInteger requests) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/updates/latest", exchange -> {
            requests.incrementAndGet();
            try {
                exchange.sendResponseHeaders(status, body.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(body);
                }
            } finally {
                exchange.close();
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1";
    }

    private UpdateCheckResult check(String base, String installed) throws Exception {
        return new UpdateChecker(base, installed, true, key::getPublic)
                .check().get(15, TimeUnit.SECONDS);
    }

    @Test
    void buildVersionIsNumericAndComesFromMaven() {
        assertDoesNotThrow(() -> MsiVersion.parse(AppConfig.APP_VERSION));
    }

    @Test
    void numericVersionsAndLimits() {
        assertTrue(MsiVersion.parse("1.1.10").compareTo(MsiVersion.parse("1.1.9")) > 0);
        assertEquals("255.255.65535", MsiVersion.parse("255.255.65535").toString());
        for (String value : new String[]{"256.1.0", "1.256.0", "1.0.65536", "01.1.0", "1.0", "1.0.0-SNAPSHOT", "1.0.0 "}) {
            assertThrows(IllegalArgumentException.class, () -> MsiVersion.parse(value));
        }
    }

    @Test
    void publicPemAndPlatformValidation() throws Exception {
        String pem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(key.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----\n";
        assertArrayEquals(key.getPublic().getEncoded(),
                ReleaseVerifier.readPublicKey(pem.getBytes(StandardCharsets.UTF_8)).getEncoded());
        assertThrows(Exception.class, () -> ReleaseVerifier.readPublicKey("-----BEGIN PRIVATE KEY-----".getBytes()));
        assertTrue(UpdateChecker.supportsPlatform("Windows 11", "amd64"));
        assertTrue(UpdateChecker.supportsPlatform("Windows 10", "x86_64"));
        assertFalse(UpdateChecker.supportsPlatform("Linux", "amd64"));
        assertFalse(UpdateChecker.supportsPlatform("Windows 11", "aarch64"));
    }

    @Test
    void higherVerifiedReleaseIsAvailable() throws Exception {
        String url = serve(200, signed(manifest("1.1.10")), new AtomicInteger());
        var result = check(url, "1.1.9");
        assertEquals(AVAILABLE, result.status());
        assertEquals("SmartATM-1.1.10.msi", result.release().filename());
        assertEquals("Amélioration", result.release().notesFr());
    }

    @Test
    void equalVersionIsNotOffered() throws Exception {
        assertEquals(UP_TO_DATE, check(serve(200, signed(manifest("1.0.1")), new AtomicInteger()), "1.0.1").status());
    }

    @Test
    void olderVersionIsNotOffered() throws Exception {
        assertEquals(UP_TO_DATE, check(serve(200, signed(manifest("1.0.0")), new AtomicInteger()), "1.0.1").status());
    }

    @Test
    void emptyCatalogIsUpToDate() throws Exception {
        byte[] empty = "{\"success\":true,\"code\":\"SUCCESS\",\"data\":{\"release\":null}}".getBytes(StandardCharsets.UTF_8);
        assertEquals(UP_TO_DATE, check(serve(200, empty, new AtomicInteger()), "1.0.1").status());
    }

    @Test
    void tamperedManifestRejectedBeforeParsing() throws Exception {
        byte[] raw = JSON.writeValueAsBytes(manifest("1.0.2"));
        byte[] signature = sign(raw);
        raw[raw.length - 1] = ' ';
        String url = serve(200, envelope(raw, signature), new AtomicInteger());
        assertEquals(UNAVAILABLE, check(url, "1.0.1").status());
    }

    @Test
    void tamperedSignatureRejected() throws Exception {
        byte[] raw = JSON.writeValueAsBytes(manifest("1.0.2"));
        byte[] signature = sign(raw);
        signature[0] ^= 1;
        assertEquals(UNAVAILABLE, check(serve(200, envelope(raw, signature), new AtomicInteger()), "1.0.1").status());
    }

    @Test
    void wrongPublicKeyRejected() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var other = generator.generateKeyPair();
        byte[] bytes = signed(manifest("1.0.2"));
        assertThrows(java.security.GeneralSecurityException.class,
                () -> new ReleaseVerifier(other.getPublic()).verifyResponse(bytes));
    }

    @Test
    void validSignatureDoesNotBypassManifestValidation() throws Exception {
        var verifier = new ReleaseVerifier(key.getPublic());
        for (String target : new String[]{"linux", "other"}) {
            var bad = manifest("1.0.2").put("platform", target);
            assertThrows(java.io.IOException.class, () -> verifier.verifyResponse(signed(bad)));
        }
        for (ObjectNode bad : new ObjectNode[]{
                manifest("1.0.2").put("filename", "../payload.msi"),
                manifest("1.0.2").put("size_bytes", 536870913L),
                manifest("1.0.2").put("size_bytes", 1.5),
                manifest("1.0.2").put("sha256", "invalid"),
                manifest("01.0.2"),
                manifest("1.0.2").put("download_url", "https://example.invalid/")
        }) {
            assertThrows(java.io.IOException.class, () -> verifier.verifyResponse(signed(bad)));
        }
    }

    @Test
    void duplicateSignedFieldIsRejected() throws Exception {
        byte[] raw = (JSON.writeValueAsString(manifest("1.0.2")).replaceFirst("\\{", "{\"schema\":2,"))
                .getBytes(StandardCharsets.UTF_8);
        byte[] response = envelope(raw, sign(raw));
        assertThrows(java.io.IOException.class,
                () -> new ReleaseVerifier(key.getPublic()).verifyResponse(response));
    }

    @Test
    void unsupportedPlatformAndMissingKeyDoNotContactServer() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        String url = serve(200, signed(manifest("1.0.2")), requests);
        assertEquals(UNSUPPORTED_PLATFORM, new UpdateChecker(url, "1.0.1", false, key::getPublic)
                .check().get(15, TimeUnit.SECONDS).status());
        assertEquals(NOT_CONFIGURED, new UpdateChecker(url, "1.0.1", true, () -> null)
                .check().get(15, TimeUnit.SECONDS).status());
        assertEquals(0, requests.get());
    }

    @Test
    void oversizedActualResponseRejected() throws Exception {
        assertEquals(UNAVAILABLE, check(serve(200, new byte[32769], new AtomicInteger()), "1.0.1").status());
    }

    @Test
    void serverErrorDoesNotOfferUpdate() throws Exception {
        assertEquals(UNAVAILABLE, check(serve(503, new byte[]{'X'}, new AtomicInteger()), "1.0.1").status());
    }

    @Test
    void sharedCheckSendsOnlyOneRequest() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        String url = serve(200, signed(manifest("1.0.2")), requests);
        var checker = new UpdateChecker(url, "1.0.1", true, key::getPublic);
        var one = checker.check();
        var two = checker.check();
        assertEquals(AVAILABLE, one.get(15, TimeUnit.SECONDS).status());
        assertEquals(AVAILABLE, two.get(15, TimeUnit.SECONDS).status());
        assertEquals(AVAILABLE, checker.check().get(15, TimeUnit.SECONDS).status());
        assertEquals(1, requests.get());
    }

    @Test
    void usesConfiguredOriginAndRejectsRedirectsOrCredentials() throws Exception {
        assertEquals("http://127.0.0.1:8090/api/v1/updates/latest?platform=windows&arch=x64",
                UpdateChecker.checkUri("http://127.0.0.1:8090/api/v1/").toString());
        assertThrows(IllegalArgumentException.class, () -> UpdateChecker.checkUri("http://user:pw@example.invalid/api"));
        assertThrows(IllegalArgumentException.class, () -> UpdateChecker.checkUri("http://example.invalid/api?x=y"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger redirected = new AtomicInteger();
        server.createContext("/api/v1/updates/latest", x -> {
            x.getResponseHeaders().set("Location", "/redirect");
            x.sendResponseHeaders(302, -1);
            x.close();
        });
        server.createContext("/redirect", x -> {
            redirected.incrementAndGet();
            x.sendResponseHeaders(200, -1);
            x.close();
        });
        server.start();
        assertEquals(UNAVAILABLE, check("http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1", "1.0.1").status());
        assertEquals(0, redirected.get());
    }
}
