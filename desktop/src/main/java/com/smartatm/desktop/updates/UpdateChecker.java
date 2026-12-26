/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.updates;

import com.smartatm.desktop.config.AppConfig;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.PublicKey;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static com.smartatm.desktop.updates.UpdateCheckResult.Status.*;

/**
 *
 * @author styve-ndabo
 */

/** Independent, unauthenticated check. No banking token or installer action. */
public final class UpdateChecker {
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final long CACHE_NANOS = Duration.ofSeconds(30).toNanos();
    private static final String TRUSTED_KEY = "/com/smartatm/desktop/updates/release-public.pem";

    private final String apiBaseUrl;
    private final String installedVersion;
    private final boolean supported;
    private final Supplier<PublicKey> keySupplier;
    private final HttpClient http;
    private CompletableFuture<UpdateCheckResult> latest;
    private long startedAt;

    public UpdateChecker(String apiBaseUrl, String installedVersion, boolean supported,
                         Supplier<PublicKey> keySupplier) {
        this.apiBaseUrl = apiBaseUrl;
        this.installedVersion = installedVersion;
        this.supported = supported;
        this.keySupplier = keySupplier;
        // No redirects, authenticator, cookie handler or banking ApiClient.
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public static UpdateChecker forApplication() {
        return new UpdateChecker(AppConfig.API_BASE_URL, AppConfig.APP_VERSION,
                supportsPlatform(System.getProperty("os.name", ""), System.getProperty("os.arch", "")),
                UpdateChecker::loadPinnedKey);
    }

    public static boolean supportsPlatform(String os, String arch) {
        String cpu = arch.toLowerCase(Locale.ROOT);
        return os.toLowerCase(Locale.ROOT).startsWith("windows")
                && (cpu.equals("amd64") || cpu.equals("x86_64"));
    }

    private static PublicKey loadPinnedKey() {
        try (InputStream stream = UpdateChecker.class.getResourceAsStream(TRUSTED_KEY)) {
            return stream == null ? null : ReleaseVerifier.readPublicKey(stream.readNBytes(16385));
        } catch (Exception error) {
            return null; // Fail closed for updates without blocking ordinary banking.
        }
    }

    /** Share in-flight work and cache briefly across welcome-screen visits. */
    public synchronized CompletableFuture<UpdateCheckResult> check() {
        long now = System.nanoTime();
        if (latest != null && (!latest.isDone() || now - startedAt < CACHE_NANOS)) {
            return latest.copy();
        }
        startedAt = now;
        latest = CompletableFuture.supplyAsync(this::performCheck);
        return latest.copy();
    }

    private UpdateCheckResult performCheck() {
        if (!supported) return UpdateCheckResult.of(UNSUPPORTED_PLATFORM);
        ReleaseVerifier verifier;
        MsiVersion installed;
        try {
            PublicKey key = keySupplier.get();
            if (key == null) return UpdateCheckResult.of(NOT_CONFIGURED);
            verifier = new ReleaseVerifier(key);
            installed = MsiVersion.parse(installedVersion);
        } catch (Exception error) {
            return UpdateCheckResult.of(NOT_CONFIGURED);
        }

        CompletableFuture<HttpResponse<byte[]>> exchange = null;
        try {
            HttpRequest request = HttpRequest.newBuilder(checkUri(apiBaseUrl))
                    .timeout(TIMEOUT)
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache")
                    .GET()
                    .build();
            exchange = http.sendAsync(request, info ->
                    new BoundedBodySubscriber(ReleaseVerifier.MAX_RESPONSE_BYTES));
            // Also bound receipt of the body, not just response headers.
            HttpResponse<byte[]> response = exchange.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() != 200) return UpdateCheckResult.of(UNAVAILABLE);
            var release = verifier.verifyResponse(response.body());
            if (release.isEmpty() || release.get().version().compareTo(installed) <= 0) {
                return UpdateCheckResult.of(UP_TO_DATE);
            }
            return UpdateCheckResult.available(release.get());
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return UpdateCheckResult.of(UNAVAILABLE);
        } catch (Exception error) {
            return UpdateCheckResult.of(UNAVAILABLE);
        } finally {
            if (exchange != null && !exchange.isDone()) exchange.cancel(true);
        }
    }

    static URI checkUri(String baseUrl) {
        URI base = URI.create(baseUrl);
        if (!("http".equalsIgnoreCase(base.getScheme()) || "https".equalsIgnoreCase(base.getScheme()))
                || base.getHost() == null || base.getRawUserInfo() != null
                || base.getRawQuery() != null || base.getRawFragment() != null) {
            throw new IllegalArgumentException("Invalid update API base URL");
        }
        return URI.create(base.toString().replaceAll("/+$", "")
                + "/updates/latest?platform=windows&arch=x64");
    }
}
