# SmartATM Simulator - Release and demonstration guide

Phase 08.8 documentation closure | 27 December 2026

This guide describes the reported, validated MVP. The latest demonstrated
Windows client is SmartATM 1.1.1; the backend has its own independent
version. The application is a simulator, not a production banking client.
All demonstration cards, accounts, cash and transactions are simulated.

## 1. Architecture and engineering scope

```text
 Ubuntu server and optional desktop client       Windows x64 client(s)
 +--------------------------------------+     +------------------------+
 | Laravel REST API       JavaFX client |     | JavaFX + Java runtime  |
 |       |                     |        |     | Banking session + UI  |
 |       +-- MySQL banking DB  |        |     | Update manager         |
 |       +-- desktop_releases  |        |     +-----------+------------+
 |       +-- Private MSI files |        |                 |
 +--------------+--------------+--------+                 |
                +--------- HTTP(S) REST / JSON -----------+
```

The JavaFX desktop application separates presentation, navigation,
session lifecycle, HTTP communication and banking services. It uses
background network work so that I/O does not block the JavaFX application
thread. The Laravel API owns authentication, authorization, banking rules
and database transactions. Idempotency and reconciliation protect against
duplicate financial effects when the outcome of a request is uncertain.

The release lifecycle is separate from banking sessions:

```text
 Commit + push -> CI build/test -> MSI + SHA-256
      -> operator checks artifact -> signed manifest
      -> operator publishes immutable release to Laravel
      -> welcome-screen check -> client verifies RSA signature
      -> user downloads -> client verifies size and SHA-256
      -> user confirms install -> secure application shutdown
      -> Windows helper waits for exit and rechecks staged package
      -> interactive Windows Installer -> manual relaunch
```

This workflow uses application-level release signing, not Windows
Authenticode. Only the trusted public key is embedded in the application.
The signing private key is kept encrypted and outside source control,
the API and the client. The server does not grant installation authority
through arbitrary commands or download URLs.

## 2. Validation record

The following results were reported by the project owner after local,
LAN and physical Windows testing. They record the validated milestones,
not new automated test executions performed for this documentation change.

### Desktop UI/UX and native distribution

| Phase | Scope | Reported acceptance |
|---|---|---:|
| 06.2.A to 06.2.E | Final UI/UX criteria, after corrective work | 77/77 |
| 06.2.E.01 | Additional form compactness corrective checks | 9/9 |
| 06.3 | MVP documentation and regression | 11/11 |
| 07.2 | Native Linux app image, bundled runtime | 14/14 |
| 07.3 | Debian package, checksum, install/uninstall/reinstall | 14/14 |
| 07.4 | Windows MSI, independently of LAN deployment | Validated |
| 07.5 | Installed Windows client accessing Ubuntu API over LAN | 10/10 |

Linux packaging was validated during Phase 07. The Phase 08.7 report
does not establish a new Linux 1.1.1 package test or a Linux updater.

### Release manager

| Phase | Scope | Reported acceptance |
|---|---|---:|
| 08.2 | Release catalog, RSA signing, publication, LAN download | 15/15 |
| 08.3 | Version metadata, signature verification, update detection | 16/16 |
| 08.4 | Update dialogue, after corrective work | 16/16 |
| 08.4.01 | Additional dialogue resizing checks | 9/9 |
| 08.5 | Real download, progress, cancellation, integrity and cleanup | 19/19 |
| 08.6 | Guarded handoff and simulated installation on Ubuntu | 17/17 |
| 08.7 | Real Windows MSI update, 1.1.0 to 1.1.1 | 19/19 |

The corrective checks are supplemental; they are not added to the original
criterion counts. Manual acceptance checks are not automated tests.

Latest reported ordinary automated suite counts:

| Milestone | Laravel | Maven ordinary tests |
|---|---:|---:|
| 06.3 | 162 | 299 |
| 08.2 | 175 | 299 |
| 08.3 | 175 | 316 |
| 08.4 / 08.4.01 | 175 | 324 |
| 08.5 | 175 | 339 |
| 08.6 | 175 | 350 |

The latest reported standard suites total **525 passed tests**.
Nine integration tests were separately passed at the earlier Phase 05
milestone; they are not included in this total. Phase 08.7 is the separate
real installation evidence rather than an additional test suite.

### Actual Windows upgrade evidence (Phase 08.7)

- Baseline MSI 1.1.0 built, checksum verified, installed and connected to LAN API.
- MSI 1.1.1 built and verified; signed manifest and MSI published through Laravel.
- Newer version detected automatically on the installed client.
- Package downloaded and SHA-256 verification passed.
- Application closed securely before Windows Installer execution.
- Version 1.1.1 installed successfully; handoff.log and msiexec.log available.
- Staged package cleaned up; relaunch reported up-to-date.
- No duplicate installation reported; banking workflows and sessions still worked.

Keep actual CI artifacts, checksum files, relevant redacted logs and screenshots
as demonstration evidence. Do not commit private signing material, credentials,
session tokens, personal data or full unreviewed diagnostic logs.

## 3. Build and installation

Build on the target platform (or the Windows CI runner), not by trying
to run a Windows installer on Linux. The bundled runtime removes the
requirement to install a separate JDK on the client, not the native OS
library requirements or the need for the banking API.

### Linux x64 (Ubuntu/Debian)

From the repository root, using JDK 21 and Maven:

```bash
bash desktop/packaging/build-app-image-linux.sh
```

Test the native executable before packaging it:

```bash
desktop/target/packaging/app-image/SmartATM/bin/SmartATM
```

With the required Debian packaging utilities installed:

```bash
bash desktop/packaging/build-deb-linux.sh
ls -lh desktop/target/packaging/deb/
```

Check the generated package against its adjacent SHA-256 file before
installing the intended .deb with the OS package manager. Do not run the
build scripts as root. This process was validated in Phase 07; recheck the
newly built artifact before claiming validation of any subsequent version.

### Windows x64

1. Set the desktop version in desktop/pom.xml. The Maven-filtered version
   metadata and MSI filename derive from that version (without -SNAPSHOT).
2. Ensure the existing pinned RSA public key matches the one trusted by
   the server. See [trust key setup](smartatm-update-checker.md).
3. Commit and push the intended reviewed source. A CI run on an earlier
   commit will not include local, unpushed changes.
4. Run the GitHub Actions workflow **SmartATM Windows MSI** on that commit
   or branch. Supply the full API base URL in its optional api_url input
   for the intended demonstration deployment, for example
   `http://LAN_SERVER_IP:8090/api/v1` (replace LAN_SERVER_IP with the actual IPv4 address).
   For a public portfolio artifact, leave the deployment-specific default
   unset and configure the API locally on the client.
5. Download the smartatm-windows-x64 artifact containing the MSI and
   adjacent SHA-256 file. Verify the actual bytes, then install the
   package on the test Windows PC.
6. Keep the original per-user installation scope and stable MSI upgrade
   UUID. Do not change these between versions.

A Windows build host can also run the PowerShell packaging script with
JDK 21, Maven and WiX 3. The workflow and scripts are the source of truth
for build commands and artifact names.

## 4. LAN deployment

Use a controlled demonstration LAN with synthetic accounts only. The
validated LAN deployment used an Ubuntu server and API port 8090.
These are example deployment values, not fixed product requirements.
Confirm the actual Ubuntu interface and address first:

```bash
ip -4 -br addr
sudo ufw status verbose
ss -ltnp | grep ':8090'
```

With the database configured and initialized using the project's existing
demo data procedure, run the API from backend/:

```bash
php artisan migrate
LAN_SERVER_IP="REPLACE_WITH_UBUNTU_LAN_IP"
php artisan serve --host="$LAN_SERVER_IP" --port=8090
```

Adjust the host for the actual LAN. Do not use migrate:fresh on existing
banking data. This is a development server for the isolated demonstration.
Use the existing firewall policy to allow only the intended LAN clients to
reach the API port; do not expose MySQL or forward the API to the Internet.
If the restricted LAN rule is already present, leave it in place.

On Windows, check transport and configuration before login:

```powershell
$LanServerIp = 'REPLACE_WITH_UBUNTU_LAN_IP'
Test-NetConnection -ComputerName $LanServerIp -Port 8090
Invoke-RestMethod "http://${LanServerIp}:8090/api/v1/updates/latest?platform=windows&arch=x64"
```

Set the installed client's API base URL through the build's default
configuration or the SMARTATM_API_URL launch environment override
(as supported by SmartATMLauncher). For a persistent per-user override on
Windows, set the user environment variable and relaunch the application
from a process that has reloaded the environment. Never supply a bare IP,
credentials, query string or fragment as an API base URL. Use the same
correct API configuration for both banking and update checks.

The update endpoint is intentionally readable before bank-card login,
while banking operations require authentication. A successful connection
or public update response alone does not demonstrate banking authorization.

## 5. Publish and demonstrate an upgrade

See the detailed instructions, in implementation order:

- [Release catalog, signing and publication](smartatm-desktop-updates.md)
- [Pinned key and automated version checking](smartatm-update-checker.md)
- [Update dialogue](smartatm-update-manager-ui.md)
- [Download, progress and integrity checks](smartatm-update-download.md)
- [Windows handoff, diagnostics and cleanup](smartatm-update-install.md)

The 1.1.0 to 1.1.1 upgrade is already validated. Do not republish
different bytes under either version and do not downgrade the test PC
to replay the recording. For a new real demonstration, start from the
installed 1.1.1 or later verified baseline and build a strictly higher
version than both the installed client and the published catalog
(for example 1.1.2 only if it is still unused and newer).

Before publishing, compare the CI artifact hash, test the actual installer
on a suitable test client, prepare bilingual release notes, and sign the
exact manifest bytes with the already established private key. Verify the
signature using the matching public key before the operator runs the
publication command. Keep the signing key out of Git and the backend web
root; never publish synthetic test fixtures.

On the older installed Windows client:

1. Finish any active banking session and return to welcome.
2. Wait for the next periodic check or relaunch. Observe the new version.
3. Open the update dialogue and inspect versions, package details,
   release notes and manifest signature status.
4. Download. Observe byte count, progress and final hash verification.
   Cancel and retry if demonstrating error handling.
5. After verification, confirm Install and close. The client uses its
   normal secure shutdown. The helper waits for that process to exit.
6. Observe the interactive Windows Installer. Do not launch a second copy
   of the application while the installer is running.
7. Relaunch manually after successful installation. Verify the new version
   is up to date, banking works, and the launcher does not duplicate.
8. Inspect handoff.log and msiexec.log using the diagnostic procedure in
   the [installation guide](smartatm-update-install.md).

The installer uses full user interface (/qf), no automatic restart
(/norestart), and verbose logging (/L*V). No forced or unattended
installation is part of the current workflow.

## 6. Boundaries and next steps

- Banking requires the LAN API. Network faults are handled and eligible
  uncertain transactions can be reconciled during the same process, but
  there is no offline transaction queue or persistent recovery registry.
- Cash and card flows are virtual, not integration with physical hardware.
- The Windows updater supports x64 only; Linux packages are manually
  distributed in the validated scope.
- HTTP is limited to the controlled synthetic-data demonstration.
  Signatures protect release authenticity, not transport confidentiality
  or availability. Trusted HTTPS, freshness, key lifecycle and
  Authenticode are required production-hardening topics.
- No automatic rollback, unattended installation, forced privilege
  escalation, automatic reboot or automatic relaunch.
- No claim of banking production certification or complete security audit.

See [technical debt](../desktop/TECHNICAL_DEBT.md) for outstanding work.
No application source, dependency, migration or release version changes
are necessary for this documentation milestone.
