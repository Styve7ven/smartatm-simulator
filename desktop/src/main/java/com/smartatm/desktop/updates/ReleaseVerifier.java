/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.updates;

/**
 *
 * @author styve-ndabo
 */

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/** Verify the exact signed JSON bytes before parsing any release metadata. */
public final class ReleaseVerifier {
    public static final int MAX_RESPONSE_BYTES = 32768;
    private static final int MAX_MANIFEST_BYTES = 8192;
    private static final int MAX_SIGNATURE_BYTES = 1024;
    private static final long MAX_INSTALLER_BYTES = 536870912L;
    private static final Pattern SHA256 = Pattern.compile("[a-f0-9]{64}");
    private static final Pattern BAD_NOTE = Pattern.compile("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]");
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final RSAPublicKey publicKey;

    public ReleaseVerifier(PublicKey publicKey) {
        if (!(publicKey instanceof RSAPublicKey rsa)
                || rsa.getModulus().bitLength() < 2048
                || rsa.getModulus().bitLength() > 8192) {
            throw new IllegalArgumentException("Invalid RSA release public key");
        }
        this.publicKey = rsa;
    }

    public static PublicKey readPublicKey(byte[] pemBytes) throws GeneralSecurityException, IOException {
        if (pemBytes.length == 0 || pemBytes.length > 16384) {
            throw new IOException("Invalid public key size");
        }
        String pem = decodeUtf8(pemBytes).strip();
        String begin = "-----BEGIN PUBLIC KEY-----";
        String end = "-----END PUBLIC KEY-----";
        if (!pem.startsWith(begin) || !pem.endsWith(end)) {
            throw new IOException("Expected a public key PEM");
        }
        String base64 = pem.substring(begin.length(), pem.length() - end.length())
                .replaceAll("[\\r\\n\\t ]", "");
        try {
            PublicKey key = KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
            new ReleaseVerifier(key); // Validate RSA type and modulus now.
            return key;
        } catch (IllegalArgumentException error) {
            throw new GeneralSecurityException("Invalid public key PEM", error);
        }
    }

    public Optional<ReleaseInfo> verifyResponse(byte[] body)
            throws IOException, GeneralSecurityException {
        if (body.length == 0 || body.length > MAX_RESPONSE_BYTES) {
            throw new IOException("Invalid update response size");
        }
        JsonNode envelope = JSON.readTree(decodeUtf8(body));
        if (envelope == null || !envelope.isObject()
                || !envelope.path("success").isBoolean()
                || !envelope.path("success").booleanValue()
                || !"SUCCESS".equals(envelope.path("code").asText())
                || !envelope.path("data").isObject()
                || !envelope.path("data").has("release")) {
            throw new IOException("Invalid update response envelope");
        }
        JsonNode release = envelope.path("data").get("release");
        if (release.isNull()) return Optional.empty();
        if (!release.isObject() || release.size() != 2
                || !release.path("manifest_base64").isTextual()
                || !release.path("signature_base64").isTextual()) {
            throw new IOException("Invalid signed release envelope");
        }

        byte[] raw = fromBase64(release.get("manifest_base64").textValue(), MAX_MANIFEST_BYTES);
        byte[] signature = fromBase64(release.get("signature_base64").textValue(), MAX_SIGNATURE_BYTES);
        if (signature.length != (publicKey.getModulus().bitLength() + 7) / 8) {
            throw new GeneralSecurityException("Invalid release signature length");
        }
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(publicKey);
        verifier.update(raw);
        if (!verifier.verify(signature)) {
            throw new GeneralSecurityException("Release signature rejected");
        }
        return Optional.of(parseManifest(raw));
    }

    private static ReleaseInfo parseManifest(byte[] raw) throws IOException {
        JsonNode m = JSON.readTree(decodeUtf8(raw));
        if (m == null || !m.isObject() || m.size() != 9
                || !m.path("schema").isIntegralNumber() || !m.path("schema").canConvertToInt()
                || m.path("schema").intValue() != 1
                || !"smartatm-desktop".equals(text(m, "product"))
                || !"windows".equals(text(m, "platform"))
                || !"x64".equals(text(m, "architecture"))) {
            throw new IOException("Unsupported release schema or target");
        }

        MsiVersion version;
        try {
            version = MsiVersion.parse(text(m, "version"));
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid release version", error);
        }
        String filename = text(m, "filename");
        String sha256 = text(m, "sha256");
        JsonNode size = m.path("size_bytes");
        if (!filename.equals("SmartATM-" + version + ".msi")
                || !SHA256.matcher(sha256).matches()
                || !size.isIntegralNumber() || !size.canConvertToLong()
                || size.longValue() < 1 || size.longValue() > MAX_INSTALLER_BYTES) {
            throw new IOException("Invalid signed package metadata");
        }
        JsonNode notes = m.path("notes");
        if (!notes.isObject() || notes.size() != 2) {
            throw new IOException("Invalid release notes");
        }
        String fr = text(notes, "fr");
        String en = text(notes, "en");
        for (String note : new String[]{fr, en}) {
            if (note.isBlank() || note.getBytes(StandardCharsets.UTF_8).length > 2000
                    || BAD_NOTE.matcher(note).find()) {
                throw new IOException("Invalid release notes");
            }
        }
        return new ReleaseInfo(version, filename, size.longValue(), sha256, fr, en);
    }

    private static String text(JsonNode node, String field) throws IOException {
        JsonNode value = node.path(field);
        if (!value.isTextual()) throw new IOException("Invalid signed field");
        return value.textValue();
    }

    private static byte[] fromBase64(String value, int maximum) throws IOException {
        if (value.isEmpty() || value.length() > ((maximum + 2) / 3) * 4) {
            throw new IOException("Invalid encoded release size");
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(value);
            if (bytes.length == 0 || bytes.length > maximum
                    || !Base64.getEncoder().encodeToString(bytes).equals(value)) {
                throw new IOException("Invalid release encoding");
            }
            return bytes;
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid release encoding", error);
        }
    }

    private static String decodeUtf8(byte[] bytes) throws IOException {
        // The default decoder reports malformed UTF-8 rather than replacing it.
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    }
}
