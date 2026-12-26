package com.smartatm.desktop.updates;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.smartatm.desktop.updates.UpdateDownloader.Failure.*;
import static com.smartatm.desktop.updates.UpdateDownloader.Stage.*;
import static org.junit.jupiter.api.Assertions.*;

class UpdateDownloaderTest {
    private static final byte[] PAYLOAD = "SmartATM test bytes, not an installer".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final MsiVersion INSTALLED = MsiVersion.parse("1.0.1");
    private static final MsiVersion OFFERED = MsiVersion.parse("1.0.2");
    private static final String ENDPOINT = "/api/v1/updates/releases/1.0.2/download";

    @TempDir Path root;
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    private ReleaseInfo release() throws Exception {
        return new ReleaseInfo(OFFERED, "SmartATM-1.0.2.msi", PAYLOAD.length,
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(PAYLOAD)),
                "Test", "Test");
    }

    private String serve(HttpHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(ENDPOINT, exchange -> {
            try {
                handler.handle(exchange);
            } finally {
                exchange.close();
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1";
    }

    private UpdateDownloader downloader(String base) {
        return new UpdateDownloader(base, INSTALLED, Duration.ofSeconds(5), root);
    }

    private static void send(HttpExchange exchange, byte[] bytes, long length) throws IOException {
        exchange.sendResponseHeaders(200, length);
        exchange.getResponseBody().write(bytes);
    }

    private void emptyDirectory() throws IOException {
        try (var paths = Files.list(root)) {
            assertEquals(0L, paths.count(), "No partial or rejected package should remain");
        }
    }

    private void expectFailure(UpdateDownloader downloader, ReleaseInfo release,
                               UpdateDownloader.Failure reason) throws Exception {
        var error = assertThrows(UpdateDownloader.DownloadException.class,
                () -> downloader.download(release, progress -> {}));
        assertEquals(reason, error.failure());
        emptyDirectory();
    }

    @Test
    void streamsExactBytesAndReportsProgressThenDeletesOnClose() throws Exception {
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> cookie = new AtomicReference<>();
        var base = serve(x -> {
            authorization.set(x.getRequestHeaders().getFirst("Authorization"));
            cookie.set(x.getRequestHeaders().getFirst("Cookie"));
            send(x, PAYLOAD, PAYLOAD.length);
        });
        List<UpdateDownloader.Progress> events = new ArrayList<>();
        Path verified;
        try (var result = downloader(base).download(release(), events::add)) {
            verified = result.path();
            assertEquals("SmartATM-1.0.2.msi", verified.getFileName().toString());
            assertArrayEquals(PAYLOAD, Files.readAllBytes(verified));
            assertFalse(Files.exists(verified.resolveSibling("package.part")));
            assertEquals(CONNECTING, events.getFirst().stage());
            assertEquals(VERIFYING, events.getLast().stage());
            assertTrue(events.stream().anyMatch(p -> p.stage() == DOWNLOADING
                    && p.received() == PAYLOAD.length));
            assertNull(authorization.get());
            assertNull(cookie.get());
        }
        assertFalse(Files.exists(verified));
        emptyDirectory();
    }

    @Test
    void acceptsChunkedTransferWithExactSignedLengthAndHash() throws Exception {
        var base = serve(x -> send(x, PAYLOAD, 0));
        try (var result = downloader(base).download(release(), progress -> {})) {
            assertArrayEquals(PAYLOAD, Files.readAllBytes(result.path()));
        }
        emptyDirectory();
    }

    @Test
    void sameLengthTamperedBytesAreRejected() throws Exception {
        byte[] invalid = PAYLOAD.clone();
        invalid[0] ^= 1;
        expectFailure(downloader(serve(x -> send(x, invalid, invalid.length))), release(), HASH);
    }

    @Test
    void incompleteChunkedBodyIsRejected() throws Exception {
        expectFailure(downloader(serve(x -> send(x, new byte[1], 0))), release(), SIZE);
    }

    @Test
    void oversizedChunkedBodyIsRejected() throws Exception {
        expectFailure(downloader(serve(x -> send(x, new byte[PAYLOAD.length + 1], 0))), release(), SIZE);
    }

    @Test
    void wrongContentLengthIsRejected() throws Exception {
        expectFailure(downloader(serve(x -> send(x, new byte[1], 1))), release(), SIZE);
    }

    @Test
    void serverErrorIsRejected() throws Exception {
        expectFailure(downloader(serve(x -> x.sendResponseHeaders(503, -1))), release(), RESPONSE);
    }

    @Test
    void redirectIsNeverFollowed() throws Exception {
        AtomicInteger redirects = new AtomicInteger();
        String base = serve(x -> {
            x.getResponseHeaders().set("Location", "/other");
            x.sendResponseHeaders(302, -1);
        });
        server.createContext("/other", x -> {
            redirects.incrementAndGet();
            x.sendResponseHeaders(200, -1);
            x.close();
        });
        expectFailure(downloader(base), release(), RESPONSE);
        assertEquals(0, redirects.get());
    }

    @Test
    void unexpectedEncodingIsRejected() throws Exception {
        String base = serve(x -> {
            x.getResponseHeaders().set("Content-Encoding", "gzip");
            send(x, PAYLOAD, PAYLOAD.length);
        });
        expectFailure(downloader(base), release(), RESPONSE);
    }

    @Test
    void partialContentIsRejected() throws Exception {
        String base = serve(x -> {
            x.getResponseHeaders().set("Content-Range", "bytes 0-0/" + PAYLOAD.length);
            x.sendResponseHeaders(206, 1);
            x.getResponseBody().write(0);
        });
        expectFailure(downloader(base), release(), RESPONSE);
    }

    @Test
    void invalidReleaseCannotOpenNetworkOrCreateFile() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        String base = serve(x -> {
            requests.incrementAndGet();
            send(x, PAYLOAD, PAYLOAD.length);
        });
        var valid = release();
        for (var invalid : List.of(
                new ReleaseInfo(INSTALLED, "SmartATM-1.0.1.msi", valid.sizeBytes(), valid.sha256(), "x", "x"),
                new ReleaseInfo(OFFERED, "../payload.msi", valid.sizeBytes(), valid.sha256(), "x", "x"),
                new ReleaseInfo(OFFERED, valid.filename(), 536870913, valid.sha256(), "x", "x"),
                new ReleaseInfo(OFFERED, valid.filename(), 0, valid.sha256(), "x", "x"),
                new ReleaseInfo(OFFERED, valid.filename(), valid.sizeBytes(), "bad", "x", "x"))) {
            expectFailure(downloader(base), invalid, INVALID_RELEASE);
        }
        assertEquals(0, requests.get());
    }

    @Test
    void constructsOnlyTheConfiguredVersionEndpoint() {
        assertEquals("http://127.0.0.1:8090" + ENDPOINT,
                UpdateDownloader.downloadUri("http://127.0.0.1:8090/api/v1/", OFFERED).toString());
        for (String bad : List.of("ftp://example.invalid/api", "http://user:pw@example.invalid/api",
                "http://example.invalid/api?q=1", "http://example.invalid/api#fragment")) {
            assertThrows(IllegalArgumentException.class, () -> UpdateDownloader.downloadUri(bad, OFFERED));
        }
    }

    @Test
    void cancellationDuringBodyTransferRemovesPartialFile() throws Exception {
        CountDownLatch releaseServer = new CountDownLatch(1);
        CountDownLatch received = new CountDownLatch(1);
        String base = serve(x -> {
            x.sendResponseHeaders(200, PAYLOAD.length);
            x.getResponseBody().write(PAYLOAD, 0, 1);
            x.getResponseBody().flush();
            try { releaseServer.await(8, TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try (var ignored = downloader(base).download(uncheckedRelease(), p -> {
                if (p.stage() == DOWNLOADING) received.countDown();
            })) {
                failure.set(new AssertionError("Unexpected success"));
            } catch (Throwable e) {
                failure.set(e);
            }
        });
        worker.start();
        try {
            assertTrue(received.await(5, TimeUnit.SECONDS), "Body should have started");
            worker.interrupt();
            worker.join(5000);
            assertFalse(worker.isAlive());
            assertInstanceOf(InterruptedException.class, failure.get());
            emptyDirectory();
        } finally {
            releaseServer.countDown();
            worker.interrupt();
            worker.join(5000);
        }
    }

    @Test
    void deadlineAlsoCoversStalledBody() throws Exception {
        CountDownLatch releaseServer = new CountDownLatch(1);
        String base = serve(x -> {
            x.sendResponseHeaders(200, PAYLOAD.length);
            x.getResponseBody().write(PAYLOAD, 0, 1);
            x.getResponseBody().flush();
            try { releaseServer.await(5, TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        try {
            expectFailure(new UpdateDownloader(base, INSTALLED, Duration.ofMillis(800), root), release(), TIMEOUT);
        } finally {
            releaseServer.countDown();
        }
    }

    @Test
    void retryAfterFailureUsesFreshFile() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        String base = serve(x -> {
            byte[] bytes = PAYLOAD.clone();
            if (calls.incrementAndGet() == 1) bytes[0] ^= 1;
            send(x, bytes, bytes.length);
        });
        var downloader = downloader(base);
        expectFailure(downloader, release(), HASH);
        try (var result = downloader.download(release(), progress -> {})) {
            assertArrayEquals(PAYLOAD, Files.readAllBytes(result.path()));
        }
        assertEquals(2, calls.get());
        emptyDirectory();
    }

    private ReleaseInfo uncheckedRelease() {
        try { return release(); }
        catch (Exception e) { throw new AssertionError(e); }
    }
}
