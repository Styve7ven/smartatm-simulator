package com.smartatm.desktop.updates;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class InstallerHandoffTest {
    private static final MsiVersion INSTALLED = MsiVersion.parse("1.1.0");
    private static final MsiVersion OFFERED = MsiVersion.parse("1.1.1");
    private static final byte[] PAYLOAD = "Synthetic SmartATM update, not an MSI".getBytes(StandardCharsets.UTF_8);
    @TempDir Path root;

    private ReleaseInfo release() throws Exception {
        return new ReleaseInfo(OFFERED, "SmartATM-1.1.1.msi", PAYLOAD.length,
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(PAYLOAD)), "Test", "Test");
    }

    private Path source() throws IOException {
        return Files.write(root.resolve("SmartATM-1.1.1.msi"), PAYLOAD);
    }

    private Path logsRoot() { return root.resolve("User data & logs"); }

    private InstallerHandoff handoff(InstallerHandoff.Starter starter) {
        return handoff(starter, Duration.ofMillis(300));
    }

    private InstallerHandoff handoff(InstallerHandoff.Starter starter, Duration timeout) {
        return new InstallerHandoff(INSTALLED, logsRoot(), root.resolve("powershell.exe"),
                root.resolve("msiexec.exe"), timeout, starter);
    }

    private static final class FakeProcess extends Process {
        private volatile boolean alive = true;
        @Override public OutputStream getOutputStream() { return OutputStream.nullOutputStream(); }
        @Override public InputStream getInputStream() { return InputStream.nullInputStream(); }
        @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }
        @Override public int waitFor() { return 0; }
        @Override public int exitValue() {
            if (alive) throw new IllegalThreadStateException();
            return 0;
        }
        @Override public void destroy() { alive = false; }
        @Override public Process destroyForcibly() { destroy(); return this; }
        @Override public boolean isAlive() { return alive; }
    }

    private static FakeProcess ready(ProcessBuilder builder) throws IOException {
        Path run = builder.directory().toPath();
        Files.writeString(run.resolve("handoff.log"), "Test helper, no process launched");
        Files.createFile(run.resolve("ready"));
        return new FakeProcess();
    }

    private Path onlyRun() throws IOException {
        try (var children = Files.list(logsRoot())) {
            var runs = children.toList();
            assertEquals(1, runs.size());
            return runs.getFirst();
        }
    }

    private void assertClean(Path run) {
        assertFalse(Files.exists(run.resolve("SmartATM-1.1.1.msi")));
        assertFalse(Files.exists(run.resolve("ready")));
        assertFalse(Files.exists(run.resolve("permit")));
    }

    @Test
    void stagingIsIndependentAndNotAuthorizedByPreparation() throws Exception {
        Path original = source();
        AtomicReference<ProcessBuilder> launched = new AtomicReference<>();
        var pending = handoff(builder -> { launched.set(builder); return ready(builder); }).prepare(original, release());
        Path run = pending.logsDirectory();
        try {
            assertArrayEquals(PAYLOAD, Files.readAllBytes(run.resolve("SmartATM-1.1.1.msi")));
            assertFalse(Files.exists(run.resolve("permit")));
            Files.delete(original); // Simulate original dialog cleanup.
            assertArrayEquals(PAYLOAD, Files.readAllBytes(run.resolve("SmartATM-1.1.1.msi")));
            assertEquals(run.toString(), launched.get().environment().get("SMARTATM_HANDOFF_DIRECTORY"));
            pending.authorize();
            assertTrue(Files.isRegularFile(run.resolve("permit")));
        } finally {
            pending.cancel();
        }
        assertClean(run);
        assertTrue(Files.exists(run.resolve("handoff.log")));
    }

    @Test
    void pathsArePassedAsDataAndHelperUsesFixedInteractiveCommand() throws Exception {
        AtomicReference<ProcessBuilder> launched = new AtomicReference<>();
        var pending = handoff(builder -> { launched.set(builder); return ready(builder); }).prepare(source(), release());
        try {
            var builder = launched.get();
            List<String> command = builder.command();
            assertEquals(root.resolve("powershell.exe").toString(), command.getFirst());
            assertTrue(command.containsAll(List.of("-NoProfile", "-NonInteractive", "-EncodedCommand")));
            assertFalse(command.contains("-ExecutionPolicy"));
            assertEquals(root.resolve("msiexec.exe").toString(), builder.environment().get("SMARTATM_HANDOFF_MSIEXEC"));
            assertEquals(pending.logsDirectory().resolve(release().filename()).toString(),
                    builder.environment().get("SMARTATM_HANDOFF_PACKAGE"));
            assertEquals(release().sha256(), builder.environment().get("SMARTATM_HANDOFF_HASH"));
            String script = new String(Base64.getDecoder().decode(command.getLast()), StandardCharsets.UTF_16LE);
            assertTrue(script.contains("/qf /norestart /L*V"));
            assertTrue(script.contains("Start-Process -FilePath $env:SMARTATM_HANDOFF_MSIEXEC"));
            assertFalse(script.contains("Invoke-Expression"));
            assertFalse(script.contains("-Verb RunAs"));
            assertTrue(script.indexOf("WaitForExit(90000)") < script.indexOf("Get-FileHash"));
            assertTrue(script.indexOf("Get-FileHash") < script.indexOf("Start-Process"));
        } finally { pending.cancel(); }
    }

    @Test
    void tamperedSourceIsRejectedBeforeStartingHelper() throws Exception {
        Path original = source();
        byte[] changed = PAYLOAD.clone();
        changed[0] ^= 1;
        Files.write(original, changed);
        AtomicInteger launches = new AtomicInteger();
        assertThrows(IOException.class, () -> handoff(builder -> {
            launches.incrementAndGet(); return ready(builder);
        }).prepare(original, release()));
        assertEquals(0, launches.get());
        assertClean(onlyRun());
    }

    @Test
    void oldReleaseAndUntrustedFilenameAreRejected() throws Exception {
        var release = release();
        Path original = source();
        var handoff = handoff(builder -> { throw new AssertionError("Unexpected process"); });
        assertThrows(IOException.class, () -> handoff.prepare(original,
                new ReleaseInfo(INSTALLED, "SmartATM-1.1.0.msi", release.sizeBytes(), release.sha256(), "x", "x")));
        assertThrows(IOException.class, () -> handoff.prepare(original,
                new ReleaseInfo(OFFERED, "../payload.msi", release.sizeBytes(), release.sha256(), "x", "x")));
        assertFalse(Files.exists(logsRoot()));
    }

    @Test
    void sizeMismatchIsRejectedBeforeStaging() throws Exception {
        Path original = source();
        Files.write(original, new byte[1]);
        assertThrows(IOException.class, () -> handoff(builder -> {
            throw new AssertionError("Unexpected process");
        }).prepare(original, release()));
        assertFalse(Files.exists(logsRoot()));
    }

    @Test
    void helperStartFailureCleansStaging() throws Exception {
        assertThrows(IOException.class, () -> handoff(builder -> {
            throw new IOException("Synthetic startup failure");
        }).prepare(source(), release()));
        assertClean(onlyRun());
    }

    @Test
    void readinessTimeoutCancelsHelperAndCleansStaging() throws Exception {
        FakeProcess fake = new FakeProcess();
        assertThrows(IOException.class, () -> handoff(builder -> fake).prepare(source(), release()));
        assertFalse(fake.isAlive());
        assertClean(onlyRun());
    }

    @Test
    void deadHelperCannotBeAuthorized() throws Exception {
        FakeProcess fake = new FakeProcess();
        var pending = handoff(builder -> { ready(builder); return fake; }).prepare(source(), release());
        try {
            fake.destroy();
            assertThrows(IOException.class, pending::authorize);
            assertFalse(Files.exists(pending.logsDirectory().resolve("permit")));
        } finally { pending.cancel(); }
        assertClean(pending.logsDirectory());
    }

    @Test
    void cancellationRevokesPermitAndRetainsDiagnostics() throws Exception {
        var pending = handoff(InstallerHandoffTest::ready).prepare(source(), release());
        pending.authorize();
        assertThrows(IOException.class, pending::authorize);
        pending.cancel();
        pending.cancel();
        assertThrows(IOException.class, pending::authorize);
        assertClean(pending.logsDirectory());
        assertTrue(Files.exists(pending.logsDirectory().resolve("handoff.log")));
    }

    @Test
    void interruptDuringReadinessCancelsHelper() throws Exception {
        FakeProcess fake = new FakeProcess();
        CountDownLatch started = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Path original = source();
        ReleaseInfo release = release();
        Thread worker = new Thread(() -> {
            try {
                handoff(builder -> { started.countDown(); return fake; }, Duration.ofSeconds(5))
                        .prepare(original, release).cancel();
            } catch (Throwable error) { failure.set(error); }
        });
        worker.start();
        try {
            assertTrue(started.await(3, TimeUnit.SECONDS));
            worker.interrupt();
            worker.join(3000);
            assertFalse(worker.isAlive());
            assertInstanceOf(InterruptedException.class, failure.get());
            assertFalse(fake.isAlive());
            assertClean(onlyRun());
        } finally {
            worker.interrupt();
            worker.join(3000);
        }
    }

    @Test
    void platformGateAllowsOnlyWindowsX64() {
        assertTrue(InstallerHandoff.supportsPlatform("Windows 11", "amd64"));
        assertTrue(InstallerHandoff.supportsPlatform("Windows 10", "x86_64"));
        assertFalse(InstallerHandoff.supportsPlatform("Windows 11", "aarch64"));
        assertFalse(InstallerHandoff.supportsPlatform("Linux", "amd64"));
    }
}
