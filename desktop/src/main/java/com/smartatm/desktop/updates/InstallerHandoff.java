package com.smartatm.desktop.updates;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Prepares a separate, user-level Windows Installer helper. No shell interpolation. */
public final class InstallerHandoff {
    private static final String RESOURCE = "/com/smartatm/desktop/updates/install-handoff.ps1";
    private static final System.Logger LOG = System.getLogger(InstallerHandoff.class.getName());

    @FunctionalInterface
    interface Starter {
        Process start(ProcessBuilder builder) throws IOException;
    }

    /** Until authorize() succeeds, the helper must never run Windows Installer. */
    public interface Pending {
        Path logsDirectory();
        void authorize() throws IOException;
        void cancel();
    }

    private final MsiVersion installed;
    private final Path root;
    private final Path powershell;
    private final Path msiexec;
    private final Duration readyTimeout;
    private final Starter starter;

    InstallerHandoff(MsiVersion installed, Path root, Path powershell, Path msiexec,
                     Duration readyTimeout, Starter starter) {
        this.installed = Objects.requireNonNull(installed);
        this.root = Objects.requireNonNull(root).toAbsolutePath().normalize();
        this.powershell = Objects.requireNonNull(powershell).toAbsolutePath().normalize();
        this.msiexec = Objects.requireNonNull(msiexec).toAbsolutePath().normalize();
        this.readyTimeout = Objects.requireNonNull(readyTimeout);
        this.starter = Objects.requireNonNull(starter);
        if (readyTimeout.isZero() || readyTimeout.isNegative()) throw new IllegalArgumentException("Invalid timeout");
    }

    static boolean supportsPlatform(String os, String architecture) {
        String arch = architecture.toLowerCase(Locale.ROOT);
        return os.toLowerCase(Locale.ROOT).startsWith("windows")
                && (arch.equals("amd64") || arch.equals("x86_64"));
    }

    public static Optional<InstallerHandoff> forApplication(MsiVersion installed) {
        if (!supportsPlatform(System.getProperty("os.name", ""), System.getProperty("os.arch", ""))) {
            return Optional.empty();
        }
        try {
            String win = System.getenv("SystemRoot");
            String local = System.getenv("LOCALAPPDATA");
            if (win == null || win.isBlank() || local == null || local.isBlank()) return Optional.empty();
            Path windows = Path.of(win);
            Path localAppData = Path.of(local);
            if (!windows.isAbsolute() || !localAppData.isAbsolute()) return Optional.empty();
            Path system = windows.resolve("System32");
            Path ps = system.resolve("WindowsPowerShell/v1.0/powershell.exe");
            Path msi = system.resolve("msiexec.exe");
            if (!Files.isRegularFile(ps) || !Files.isRegularFile(msi)) return Optional.empty();
            return Optional.of(new InstallerHandoff(installed, localAppData.resolve("SmartATM-UpdateManager/updates"),
                    ps, msi, Duration.ofSeconds(12), ProcessBuilder::start));
        } catch (RuntimeException error) {
            return Optional.empty();
        }
    }

    /** Called on a worker thread. The original temporary download remains owned by the dialog. */
    public Pending prepare(Path source, ReleaseInfo release) throws IOException, InterruptedException {
        validate(source, release);
        if (Thread.interrupted()) throw new InterruptedException();
        Files.createDirectories(root);
        Path run = Files.createTempDirectory(root, "update-" + release.version() + "-");
        Path staged = run.resolve(release.filename());
        Process helper = null;
        boolean prepared = false;
        try {
            // A separate copy survives the existing dialog/shutdown disposal cascade.
            Files.copy(source, staged);
            UpdateDownloader.verifyFile(staged, release);
            if (Thread.interrupted()) throw new InterruptedException();

            // EncodedCommand merely transports the fixed, auditable resource without
            // native quoting problems; it does not change execution policy.
            ProcessBuilder builder = new ProcessBuilder(powershell.toString(),
                    "-NoLogo", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
                    "-EncodedCommand", encodedHelper());
            builder.directory(run.toFile());
            builder.redirectErrorStream(true);
            builder.redirectOutput(run.resolve("handoff.log").toFile());
            var env = builder.environment();
            env.put("SMARTATM_HANDOFF_DIRECTORY", run.toString());
            env.put("SMARTATM_HANDOFF_PACKAGE", staged.toString());
            env.put("SMARTATM_HANDOFF_SIZE", Long.toString(release.sizeBytes()));
            env.put("SMARTATM_HANDOFF_HASH", release.sha256());
            env.put("SMARTATM_HANDOFF_PARENT", Long.toString(ProcessHandle.current().pid()));
            env.put("SMARTATM_HANDOFF_MSIEXEC", msiexec.toString());

            helper = starter.start(builder);
            long start = System.nanoTime();
            while (!Files.isRegularFile(run.resolve("ready"), LinkOption.NOFOLLOW_LINKS)) {
                if (!helper.isAlive() || System.nanoTime() - start >= readyTimeout.toNanos()) {
                    throw new IOException("Installer helper failed to become ready");
                }
                Thread.sleep(50);
            }
            if (!helper.isAlive()) throw new IOException("Installer helper exited");
            if (Thread.interrupted()) throw new InterruptedException();
            prepared = true;
            return new Prepared(run, staged, helper);
        } finally {
            if (!prepared) {
                stop(helper);
                cleanup(run, staged);
            }
        }
    }

    private void validate(Path source, ReleaseInfo release) throws IOException {
        if (release == null || release.version() == null || release.version().compareTo(installed) <= 0
                || !("SmartATM-" + release.version() + ".msi").equals(release.filename())
                || release.sizeBytes() < 1 || release.sizeBytes() > 536870912L
                || release.sha256() == null || !release.sha256().matches("[a-f0-9]{64}")
                || source == null || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)
                || !release.filename().equals(source.getFileName().toString())
                || Files.size(source) != release.sizeBytes()) {
            throw new IOException("Invalid installation package");
        }
    }

    private static String encodedHelper() throws IOException {
        try (var stream = InstallerHandoff.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) throw new IOException("Installer helper resource not found");
            String script = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        }
    }

    private static void stop(Process helper) {
        if (helper != null && helper.isAlive()) {
            try { helper.destroyForcibly(); }
            catch (RuntimeException error) {
                LOG.log(System.Logger.Level.WARNING, "Unable to cancel installer helper", error);
            }
        }
    }

    private static void cleanup(Path run, Path staged) {
        for (Path file : new Path[]{run.resolve("permit"), staged, run.resolve("ready")}) {
            try { Files.deleteIfExists(file); }
            catch (IOException error) {
                LOG.log(System.Logger.Level.WARNING, "Unable to clean installer staging", error);
            }
        }
    }

    private static final class Prepared implements Pending {
        private final Path run;
        private final Path staged;
        private final Process helper;
        private boolean cancelled;
        private boolean authorized;

        Prepared(Path run, Path staged, Process helper) {
            this.run = run;
            this.staged = staged;
            this.helper = helper;
        }

        @Override public Path logsDirectory() { return run; }

        @Override public synchronized void authorize() throws IOException {
            if (cancelled || authorized || !helper.isAlive()
                    || !Files.isRegularFile(run.resolve("ready"), LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Installer helper no longer ready");
            }
            Files.createFile(run.resolve("permit"));
            authorized = true;
        }

        /** Can also revoke an authorized handoff if requesting application shutdown failed. */
        @Override public synchronized void cancel() {
            if (cancelled) return;
            cancelled = true;
            try { Files.deleteIfExists(run.resolve("permit")); }
            catch (IOException error) {
                LOG.log(System.Logger.Level.WARNING, "Unable to revoke installer authorization", error);
            }
            stop(helper);
            cleanup(run, staged);
        }
    }
}
