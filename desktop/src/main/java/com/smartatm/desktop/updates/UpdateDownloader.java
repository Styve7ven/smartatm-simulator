package com.smartatm.desktop.updates;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/** Blocking transfer for a release already authenticated by ReleaseVerifier.
 * Call only on a worker thread. No banking credentials, redirects or execution.
 */
public final class UpdateDownloader implements AutoCloseable {
    private static final long MAX_BYTES = 536870912L;
    private static final int BUFFER_SIZE = 65536;
    private static final long PROGRESS_INTERVAL = Duration.ofMillis(100).toNanos();

    public enum Stage { CONNECTING, DOWNLOADING, VERIFYING }
    public enum Failure { RESPONSE, SIZE, HASH, TIMEOUT, IO, INVALID_RELEASE }

    public record Progress(Stage stage, long received, long total) {}

    public static final class DownloadException extends IOException {
        private final Failure failure;

        private DownloadException(Failure failure) {
            super(failure.name());
            this.failure = failure;
        }

        public Failure failure() { return failure; }
    }

    /** The holder owns this temporary file and must close it after use. */
    public static final class VerifiedPackage implements AutoCloseable {
        private final Path path;

        private VerifiedPackage(Path path) { this.path = path; }

        public Path path() { return path; }

        @Override
        public void close() throws IOException {
            Files.deleteIfExists(path);
            Files.deleteIfExists(path.getParent());
        }
    }

    private final String baseUrl;
    private final MsiVersion installed;
    private final Duration timeout;
    private final Path tempRoot;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public UpdateDownloader(String baseUrl, MsiVersion installed) {
        this(baseUrl, installed, Duration.ofMinutes(10), null);
    }

    // Package-private injection for deterministic tests and local fixtures.
    UpdateDownloader(String baseUrl, MsiVersion installed, Duration timeout, Path tempRoot) {
        this.baseUrl = Objects.requireNonNull(baseUrl);
        this.installed = Objects.requireNonNull(installed);
        this.timeout = Objects.requireNonNull(timeout);
        this.tempRoot = tempRoot;
        if (timeout.isZero() || timeout.isNegative()) throw new IllegalArgumentException("Invalid timeout");
    }

    /** A dialog owns its client; release connections without blocking the FX thread. */
    @Override
    public void close() {
        http.shutdownNow();
    }

    static URI downloadUri(String baseUrl, MsiVersion version) {
        URI base = URI.create(baseUrl);
        if (!("http".equalsIgnoreCase(base.getScheme()) || "https".equalsIgnoreCase(base.getScheme()))
                || base.getHost() == null || base.getRawUserInfo() != null
                || base.getRawQuery() != null || base.getRawFragment() != null) {
            throw new IllegalArgumentException("Invalid update API base URL");
        }
        return URI.create(base.toString().replaceAll("/+$", "")
                + "/updates/releases/" + version + "/download");
    }

    private void validate(ReleaseInfo release) throws DownloadException {
        if (release == null || release.version() == null || release.version().compareTo(installed) <= 0
                || !("SmartATM-" + release.version() + ".msi").equals(release.filename())
                || release.sizeBytes() < 1 || release.sizeBytes() > MAX_BYTES
                || release.sha256() == null || !release.sha256().matches("[a-f0-9]{64}")) {
            throw new DownloadException(Failure.INVALID_RELEASE);
        }
    }

    public VerifiedPackage download(ReleaseInfo release, Consumer<Progress> progress)
            throws IOException, InterruptedException {
        validate(release);
        Objects.requireNonNull(progress);
        URI uri;
        try {
            uri = downloadUri(baseUrl, release.version());
        } catch (IllegalArgumentException error) {
            throw new DownloadException(Failure.INVALID_RELEASE);
        }

        checkInterrupted();
        Path directory = tempRoot == null ? Files.createTempDirectory("smartatm-update-")
                : Files.createTempDirectory(tempRoot, "smartatm-update-");
        Path partial = directory.resolve("package.part");
        Path target = directory.resolve(release.filename());
        boolean success = false;
        FileBody body = null;
        CompletableFuture<HttpResponse<Long>> exchange = null;
        try {
            progress.accept(new Progress(Stage.CONNECTING, 0, release.sizeBytes()));
            body = new FileBody(Files.newOutputStream(partial), release.sizeBytes(), progress);
            FileBody subscriber = body;
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(timeout)
                    .header("Accept", "application/octet-stream")
                    .header("Accept-Encoding", "identity")
                    .header("Cache-Control", "no-cache")
                    .GET().build();
            exchange = http.sendAsync(request, info -> {
                try {
                    validateHeaders(info, release.sizeBytes());
                } catch (DownloadException error) {
                    throw new CompletionException(error);
                }
                return subscriber;
            });
            HttpResponse<Long> response;
            try {
                // Unlike a headers-only timeout, this also limits the body transfer.
                response = exchange.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException error) {
                throw new DownloadException(Failure.TIMEOUT);
            } catch (ExecutionException error) {
                for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                    if (cause instanceof DownloadException e) throw e;
                    if (cause instanceof java.net.http.HttpTimeoutException) {
                        throw new DownloadException(Failure.TIMEOUT);
                    }
                }
                throw new DownloadException(Failure.IO);
            }
            if (response.body() != release.sizeBytes() || Files.size(partial) != release.sizeBytes()) {
                throw new DownloadException(Failure.SIZE);
            }
            checkInterrupted();
            progress.accept(new Progress(Stage.VERIFYING, release.sizeBytes(), release.sizeBytes()));
            // Hash the actual bytes on disk, not merely the network stream.
            verifyFile(partial, release);
            checkInterrupted();
            // Same private directory, no replacement of an existing file.
            Files.move(partial, target);
            checkInterrupted();
            success = true;
            return new VerifiedPackage(target);
        } finally {
            if (exchange != null && !exchange.isDone()) exchange.cancel(true);
            // Serialize cancellation with the subscriber's writes before deletion.
            if (body != null) body.abort();
            if (!success) {
                Files.deleteIfExists(partial);
                Files.deleteIfExists(target);
                Files.deleteIfExists(directory);
            }
        }
    }

    private static void validateHeaders(HttpResponse.ResponseInfo info, long expected) throws DownloadException {
        if (info.statusCode() != 200 || info.headers().firstValue("Content-Range").isPresent()
                || info.headers().allValues("Content-Encoding").stream()
                        .anyMatch(value -> !"identity".equalsIgnoreCase(value))) {
            throw new DownloadException(Failure.RESPONSE);
        }
        var lengths = info.headers().allValues("Content-Length");
        if (!lengths.isEmpty()) {
            try {
                if (lengths.size() != 1 || Long.parseLong(lengths.getFirst()) != expected) {
                    throw new DownloadException(Failure.SIZE);
                }
            } catch (NumberFormatException error) {
                throw new DownloadException(Failure.SIZE);
            }
        }
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.interrupted()) throw new InterruptedException("Transfer cancelled");
    }

    static void verifyFile(Path path, ReleaseInfo release) throws IOException, InterruptedException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        long bytes = 0;
        byte[] buffer = new byte[BUFFER_SIZE];
        try (var input = Files.newInputStream(path)) {
            int count;
            while ((count = input.read(buffer)) != -1) {
                checkInterrupted();
                bytes += count;
                if (bytes > release.sizeBytes()) throw new DownloadException(Failure.SIZE);
                digest.update(buffer, 0, count);
            }
        }
        if (bytes != release.sizeBytes()) throw new DownloadException(Failure.SIZE);
        if (!MessageDigest.isEqual(digest.digest(), HexFormat.of().parseHex(release.sha256()))) {
            throw new DownloadException(Failure.HASH);
        }
    }

    /** A bounded, back-pressured file subscriber. It never buffers an entire installer. */
    private static final class FileBody implements HttpResponse.BodySubscriber<Long> {
        private final OutputStream out;
        private final long expected;
        private final Consumer<Progress> progress;
        private final CompletableFuture<Long> result = new CompletableFuture<>();
        private final byte[] buffer = new byte[BUFFER_SIZE];
        private Flow.Subscription subscription;
        private long received;
        private long lastProgress;
        private boolean closed;

        FileBody(OutputStream out, long expected, Consumer<Progress> progress) {
            this.out = out;
            this.expected = expected;
            this.progress = progress;
        }

        @Override public CompletionStage<Long> getBody() { return result; }

        @Override public synchronized void onSubscribe(Flow.Subscription next) {
            if (closed || subscription != null) {
                next.cancel();
                return;
            }
            subscription = next;
            next.request(1);
        }

        @Override public synchronized void onNext(List<ByteBuffer> items) {
            if (closed) return;
            try {
                for (ByteBuffer item : items) {
                    if (item.remaining() > expected - received) {
                        throw new DownloadException(Failure.SIZE);
                    }
                    while (item.hasRemaining()) {
                        int count = Math.min(item.remaining(), buffer.length);
                        item.get(buffer, 0, count);
                        out.write(buffer, 0, count);
                        received += count;
                    }
                }
                long now = System.nanoTime();
                if (received == expected || now - lastProgress >= PROGRESS_INTERVAL) {
                    lastProgress = now;
                    progress.accept(new Progress(Stage.DOWNLOADING, received, expected));
                }
                subscription.request(1);
            } catch (IOException | RuntimeException error) {
                fail(error);
            }
        }

        @Override public synchronized void onError(Throwable error) { fail(error); }

        @Override public synchronized void onComplete() {
            if (closed) return;
            try {
                if (received != expected) throw new DownloadException(Failure.SIZE);
                out.close();
                closed = true;
                result.complete(received);
            } catch (IOException error) {
                fail(error);
            }
        }

        synchronized void abort() {
            fail(new IOException("Transfer stopped"));
        }

        private void fail(Throwable error) {
            if (closed) return;
            closed = true;
            if (subscription != null) subscription.cancel();
            try {
                out.close();
            } catch (IOException closeError) {
                error.addSuppressed(closeError);
            }
            result.completeExceptionally(error);
        }
    }
}
