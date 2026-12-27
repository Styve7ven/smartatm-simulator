# SmartATM Simulator

**A JavaFX desktop banking simulator backed by a Laravel REST API.**

SmartATM demonstrates end-to-end desktop engineering: a responsive
bilingual interface, transactional banking services, native installation,
multi-client LAN deployment, and a verified Windows update workflow.

An educational project built with synthetic banking data. No real bank
connection or physical cash is involved.

## Project at a glance

| Area | Demonstrated capability |
| --- | --- |
| Desktop | Java 21, JavaFX 21, asynchronous HTTP communication |
| Backend | Laravel, PHP, Sanctum, MySQL, REST / JSON |
| Quality | **525 automated tests passed** in the latest reported standard suites |
| User experience | **77/77** original UI/UX acceptance criteria validated |
| Distribution | [Public release v1.1.2](https://github.com/Styve7ven/smartatm-simulator/releases/tag/v1.1.2): Linux amd64 DEB, Windows x64 MSI, bundled Java runtime |
| Deployment | Windows desktop client connected to an Ubuntu API over a LAN |
| Updates | **Windows 1.1.0 to 1.1.1** upgrade demonstrated, 19/19 acceptance checks |

The MVP is complete for the validated demonstration scope. The first public
release, [v1.1.2](https://github.com/Styve7ven/smartatm-simulator/releases/tag/v1.1.2), provides independently configured native Windows
and Linux installers. Both public packages were validated in Phase 02.4.
The real automatic Windows upgrade remains the demonstrated 1.1.0 to 1.1.1
sequence. Test counts and manual acceptance results are reported milestone
results, not live CI metrics.

[Download v1.1.2](https://github.com/Styve7ven/smartatm-simulator/releases/tag/v1.1.2) · [Visual demo](docs/smartatm-visual-demo.md) ·
[Architecture](#architecture) · [Features](#features) ·
[Windows update workflow](#windows-update-workflow) ·
[Getting started](#getting-started) · [Testing](#testing) ·
[Documentation](#documentation)

## In action

![SmartATM withdrawal selection on Windows with USD and CDF accounts](docs/assets/screenshots/windows-withdrawal-selection.jpg)

*Real Windows desktop client: bilingual banking interface, account selection,
quick amounts, validation and session countdown.*

Explore the [visual demonstration](docs/smartatm-visual-demo.md) for the
banking workflows, native Windows deployment and the complete verified
update sequence.

## Features

- **Authentication:** virtual card selection, PIN login, token-based sessions,
  inactivity warnings, expiration and secure logout.
- **Banking:** USD/CDF balances, cash withdrawal with virtual note dispensing,
  virtual note deposit, and the 20 most recent authorized transactions.
- **Transaction reliability:** idempotent requests, duplicate debit/credit
  prevention, database transactions, and reconciliation after uncertain
  network outcomes. Eligible pending operations can be recovered after
  reauthentication within the same application process.
- **Desktop experience:** dark theme, keyboard input and focus states, compact
  responsive layouts, live banknote totals, and French/English interfaces.
- **Distribution:** native Windows and Linux packages, configurable API
  endpoint, and a Windows update manager with progress, cancellation, retry
  and explicit installation consent.

## Architecture

```text
 Ubuntu / Linux desktop        Windows x64 desktop
      JavaFX                       JavaFX + updater
         |                               |
         +-------- REST / JSON ----------+
                         |
                   Laravel REST API
                    /             \
              MySQL database    Private MSI storage
              banking data      signed release catalog
```

The desktop handles interaction, session lifecycle and asynchronous API
communication. Laravel owns authentication, authorization, banking rules
and transaction persistence. Clients never connect directly to MySQL.
Banking requires a reachable API; offline banking is outside the MVP.

| Layer | Technologies |
| --- | --- |
| Desktop | Java 21, JavaFX 21, Maven, Java HTTP Client, Jackson |
| API and data | PHP, Laravel, Laravel Sanctum, MySQL |
| Tests | JUnit 5, PHPUnit |
| Packaging | jpackage, bundled Java runtime, Linux DEB, Windows MSI, GitHub Actions |

## Windows update workflow

The update service is hosted alongside the banking API, but update discovery
takes place at the welcome screen, independently of banking authentication.

```text
 Build and test MSI in CI
          |
 Sign release manifest and publish to Laravel
          |
 Client detects newer version and verifies RSA signature
          |
 User downloads; client verifies size and SHA-256
          |
 User approves installation; application shuts down safely
          |
 Windows Installer runs; user relaunches updated client
```

The validated deployment used a real Windows PC communicating with an
Ubuntu server on the same LAN. The upgrade from 1.1.0 to 1.1.1 completed
successfully, including post-upgrade banking checks, duplicate-installation
prevention, temporary package cleanup and installer diagnostic logs.

Release manifests are signed with RSA and verified using a pinned public
key; package integrity is checked before handoff. This is application-level
release signing, not Windows Authenticode. Automatic updates currently
target Windows x64 only; installation requires consent and relaunch is
manual.

![Windows update manager showing RSA manifest verification and SHA-256 verified at 100 percent](docs/assets/updates/windows-update-sha256-verified.jpg)

*Actual 1.1.0 to 1.1.1 upgrade: verified manifest, downloaded MSI and
SHA-256 validation before installation consent.*

See the [release and demonstration guide](docs/smartatm-release-demo.md)
for build scripts, LAN setup, publication and acceptance evidence, and
the [visual update sequence](docs/smartatm-visual-demo.md#windows-update-sequence)
for screenshots of the real upgrade.

## Getting started

### Prerequisites

- A local PHP/Composer environment compatible with the backend's
  `composer.json`, and MySQL (Docker Compose or an existing local server).
- Windows x64 or a compatible Linux amd64 environment for the native client.
- JDK 21 and Maven only if running the desktop from source.

### 1. Backend

Follow the [local backend quick start](backend/README.md). It documents
database initialization, the two separate environment files, the guarded
demo seeder and the API health check. Use a new dedicated demo database.
The GitHub release does not include or host a banking server.

### 2. Desktop

Download the [public release v1.1.2](https://github.com/Styve7ven/smartatm-simulator/releases/tag/v1.1.2) and its matching
SHA-256 file. Verify the checksum before installing the correct package.

- Windows x64: compare `Get-FileHash SmartATM-1.1.2.msi -Algorithm SHA256`
  with the value in the adjacent checksum file.
- Linux amd64: run `sha256sum -c smartatm_1.1.2-1_amd64.deb.sha256`
  beside the downloaded package and checksum file.

The native packages include the Java runtime. To run from source instead,
from the repository root:

```bash
cd desktop
mvn clean javafx:run
```

The local API default is `http://127.0.0.1:8090/api/v1`.
For a distributed demonstration, configure the installed client with the
actual LAN API base URL. See the
[LAN and native installation instructions](docs/smartatm-release-demo.md).

### 3. Try the banking workflows

1. Select a demonstration card and enter its demo PIN.
2. Check the USD and CDF balances.
3. Withdraw a supported amount and collect the simulated banknotes.
4. Deposit virtual notes and confirm the amount.
5. Review the updated balances and transaction history.
6. End the session and verify card ejection.

The same workflows are available in English and French.

## Testing

Latest reported standard automated validation (Phase 08.6):

| Suite | Passed |
| --- | ---: |
| Java desktop ordinary Maven tests | 350 |
| Laravel backend tests | 175 |
| **Total** | **525** |

Nine integration tests passed separately at the earlier Phase 05 milestone.
They are not counted in 525 and are not claimed as rerun in Phase 08.6.

Run the backend and desktop test suites from the repository root, using a
dedicated test database and a configured test environment:

```bash
(cd backend && php artisan test)
(cd desktop && mvn clean test)
```

The nine API integration tests require a separately enabled test environment.
Manual acceptance is tracked independently: 77/77 UI/UX criteria after
corrective work, 10/10 LAN deployment checks, and 19/19 real Windows
upgrade checks.

See the [detailed feature and validation record](docs/smartatm-features-and-validation.md)
for historical test counts, UI/UX criteria and the development roadmap.

## Documentation

| Document | Contents |
| --- | --- |
| [Visual demonstration](docs/smartatm-visual-demo.md) | Original screenshots of Windows banking, Ubuntu deposit, MSI packaging and verified update |
| [Local backend quick start](backend/README.md) | MySQL, Laravel environment, demo data and API setup |
| [Feature and validation reference](docs/smartatm-features-and-validation.md) | Detailed features, test history and roadmap |
| [Release and demonstration guide](docs/smartatm-release-demo.md) | Native packaging, LAN deployment, real upgrade validation |
| [Release catalog](docs/smartatm-desktop-updates.md) | Manifest signing and publication |
| [Update checker](docs/smartatm-update-checker.md) | Version metadata and signature verification |
| [Update manager UI](docs/smartatm-update-manager-ui.md) | Bilingual update presentation |
| [Update download](docs/smartatm-update-download.md) | Progress, integrity, cancellation and retry |
| [Update installation](docs/smartatm-update-install.md) | Guarded installer handoff and diagnostics |
| [Technical debt](desktop/TECHNICAL_DEBT.md) | Known limitations and deferred work |

## Scope and limitations

SmartATM is a simulator, not a production banking system. The validated
LAN used HTTP in a controlled demonstration environment; trusted HTTPS
for all API traffic, release freshness and key-rotation/revocation measures,
Authenticode signing, and a formal update recovery lifecycle remain future
work. Persistent reconciliation across process restarts, physical ATM
peripherals and cash inventory management are outside the MVP.

See [Technical debt](desktop/TECHNICAL_DEBT.md) for the full list.

## Author

**Styve Ndabo** | Software Engineer, Java & Laravel Developer

[GitHub profile](https://github.com/Styve7ven)
