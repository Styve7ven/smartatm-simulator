# Phase 08.6 - Windows Installer handoff and verbose diagnostics

## Installation workflow

Phase 08.5 remains the only download path. A package must originate from a
newer release whose manifest was authenticated by the pinned RSA key, and
must pass its signed byte count and SHA-256 validation. No installer action is
available before successful download, on unsupported platforms, or when the
Windows helper tools cannot be located. The real installation action is offered
only on Windows x64 at the welcome screen, with no selected card, authenticated
session, session termination or application shutdown in progress.

1. The user selects Download and waits for verification.
2. Install and close becomes available. A separate, default-cancel confirmation
   explains that SmartATM will close. Cancel does not stage or authorize an MSI.
3. On a worker thread, the installer is copied to a unique directory outside
   the application installation tree:
   `%LOCALAPPDATA%/SmartATM-UpdateManager/updates/update-<version>-<unique>/`.
   The staged bytes are checked again for exact size and SHA-256.
4. A standalone built-in Windows PowerShell process opens the actual SmartATM
   process handle, creates a readiness marker, and waits for explicit permission.
   The Java client allows 12 seconds for readiness. The helper waits at most
   30 seconds for permission; a closed dialog or a preparation failure cannot
   authorize it.
5. Java rechecks the welcome/session guard, explicitly authorizes the prepared
   helper, then dispatches the existing main Stage close request. This reuses
   normal secure application shutdown instead of calling Platform.exit directly.
   If the shutdown request fails, the permission is revoked and the helper
   cancelled. Normal dialog cleanup deletes only the original download;
   the independent staged copy stays available to the authorized helper.
6. The helper waits up to 90 seconds for the parent process to exit. It checks
   authorization, staged size and SHA-256 again before starting the fixed native
   Windows Installer command. If a check fails it does not execute the package.

The executable is the system `msiexec.exe`; the command is equivalent to:

```powershell
msiexec.exe /i "SmartATM-1.1.1.msi" /qf /norestart /L*V "msiexec.log"
```

The actual implementation uses absolute paths, interactive full installer UI,
no automatic restart, and no silent installation, shell interpolation,
execution-policy bypass or forced elevation. Windows Installer may display
its normal permission or security prompts. PowerShell receives a fixed
UTF-16LE encoded resource and dynamic values as environment data, not code.
The helper runs at the user's existing privilege level. The existing per-user
MSI scope and stable upgrade UUID are unchanged. Close any other SmartATM
instances before installing; the helper only waits for its own parent.

## Diagnostics and cleanup

Each attempt creates its own directory outside the installed application.
`handoff.log` records readiness, authorization, waiting, verification,
launch and final Windows Installer exit code. `msiexec.log` is the actual
verbose Windows Installer log when it runs. Exit code 0 is success, 3010 is
success requiring manual restart, and 1602 is user cancellation; other exit
codes are recorded as returned. No automatic reboot or application relaunch
is implemented. The user starts SmartATM again from the normal shortcut.

Normal helper completion removes the staged MSI and handshake files while
retaining logs. Cancellation or failed preparation removes owned staging files.
Abnormal termination, access errors or forced termination of the helper
may leave a staging directory. No automatic deletion of unrelated user files,
startup recovery, MSI Authenticode signing or rollback manager is added.

After a real Windows attempt, in PowerShell:

```powershell
$root = Join-Path $env:LOCALAPPDATA 'SmartATM-UpdateManager/updates'
$attempt = Get-ChildItem -LiteralPath $root -Directory |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if ($attempt) {
    Get-Content -LiteralPath (Join-Path $attempt.FullName 'handoff.log')
    $msiLog = Join-Path $attempt.FullName 'msiexec.log'
    if (Test-Path -LiteralPath $msiLog) {
        Get-Content -LiteralPath $msiLog -Tail 40
    }
}
```

Microsoft reference: https://learn.microsoft.com/en-us/windows/win32/msi/command-line-options

## Local validation on Ubuntu (no Windows MSI execution)

```bash
cd desktop
mvn clean test
mvn -q test-compile \
  org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath \
  -DincludeScope=test \
  -Dmdep.outputFile=target/update-preview-classpath.txt
CP="target/test-classes:target/classes:$(cat target/update-preview-classpath.txt)"

java -cp "$CP" com.smartatm.desktop.updates.UpdateManagerPreview fr install
java -cp "$CP" com.smartatm.desktop.updates.UpdateManagerPreview en install
java -cp "$CP" com.smartatm.desktop.updates.UpdateManagerPreview fr install-error
java -cp "$CP" com.smartatm.desktop.updates.UpdateManagerPreview fr corrupt
```

The install and install-error preview modes use the existing loopback actual
download of inert synthetic bytes. They explicitly inject a test-only handoff:
the successful simulation rechecks the bytes and exits the preview after
confirmation; it prints a simulation message instead of launching a helper.
Installation-error simulates a failed preparation and keeps the app open with
Retry. Cancelling the confirmation leaves the verified package available;
closing the preview removes its original download. The corrupt mode cannot
enable installation. The ordinary preview with no mode remains download-only.
No PowerShell or Windows Installer program is executed by these previews.

Eleven new ordinary Maven tests use fake process handles and temporary paths
to validate staging, permission, scripts/arguments, hash and size rejection,
version/path validation, startup/readiness failure, dead helper, cancellation,
interruption and platform gating. The PowerShell resource is checked
statically, not executed on Ubuntu. Native Windows behavior was reserved for the physical Windows PC in
Phase 08.7. That phase subsequently validated the actual 1.1.0 to 1.1.1
upgrade in 19/19 acceptance checks, including secure shutdown, Windows
Installer execution, diagnostic logs, package cleanup and banking regression.
See the [release and demonstration guide](smartatm-release-demo.md) for
the consolidated validation and instructions for a future new release.
Never republish different bytes under the same signed version.

Expected totals: 350 ordinary Maven tests (339 + 11), 175 Laravel tests.
No Maven dependency, backend changes, MSI packaging changes or POM version
bump is included in Phase 08.6.
