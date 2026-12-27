# SmartATM visual demonstration

[Project overview](../README.md) · [Release and deployment guide](smartatm-release-demo.md) · [Validation record](smartatm-features-and-validation.md)

These original screenshots document the development and deployment of
SmartATM Simulator, an educational JavaFX desktop banking application.
They were captured during the December 26, 2026 validation sessions, not
generated as mockups. The account identifiers, balances and transactions
belong to the simulator's demonstration data.

The Windows screenshots show the actual test PC, including its operating
system watermark and capture border. The two Ubuntu deposit screenshots
come from an earlier UI inspection, before the final compact-layout
refinements. They illustrate the deposit workflow rather than the latest
Windows release. The acceptance counts below are reported project
validation results, not tests newly executed for this gallery.

## Native deployment

### Windows MSI packaging

![Windows Explorer displaying SmartATM 1.0.0 MSI and its SHA-256 checksum file](assets/deployment/windows-msi-artifact.jpg)

The initial Windows package (1.0.0), its checksum file and the downloaded
distribution archive. Windows packaging was validated independently of the
later 1.1.0 to 1.1.1 upgrade.

### Client-server deployment over a LAN

```text
 Windows test PC                      Ubuntu development PC
 ┌─────────────────┐                  ┌──────────────────────┐
 │ SmartATM JavaFX │── HTTP REST ────▶│ Laravel banking API  │
 │ Native MSI app  │   TCP 8090       │ and update catalog   │
 └─────────────────┘                  └──────────┬───────────┘
                                                 │
                                      MySQL + private MSI storage
```

The two physical computers communicate on the same controlled local
network. The desktop connects to the Laravel API, not directly to the
database. The API also serves the published Windows release.

Phase 07.5 reported **10/10 LAN acceptance checks**, including API
reachability from Windows, PIN authentication, balance consultation,
withdrawal, deposit, history, synchronized balances and session behavior.

Local IP addresses, firewall configuration, file-share details and raw
terminal logs are intentionally not published in this gallery. See
[LAN setup and validation](smartatm-release-demo.md) for the documented
configuration procedure and [scope and limitations](../README.md#scope-and-limitations)
for the transport-security boundary of this demonstration.

## Banking workflows

### Windows: withdrawal selection

![French withdrawal screen with a selected 50 USD amount, USD and CDF accounts and session timer](assets/screenshots/windows-withdrawal-selection.jpg)

The user selects a currency account and a predefined or custom amount.
The application shows the amount validation and keeps navigation and
session controls accessible.

### Windows: virtual cash dispensing

![Windows withdrawal screen showing a simulated 50 USD banknote ready for collection](assets/screenshots/windows-cash-dispensing.jpg)

Following confirmation, the application displays the virtual banknote,
the denomination breakdown and a cash-collection action.

### Windows: transaction history

![French transaction history containing a 50 USD withdrawal and a 30 USD deposit marked completed](assets/screenshots/windows-transaction-history.jpg)

The Windows client displays recorded transactions, with amounts,
currencies, masked account identifiers and completion status.
The history includes the completed withdrawal and a prior deposit.

### Ubuntu: virtual note deposit

![Earlier Ubuntu UI showing one 10 USD virtual note inserted and the total deposit calculated](assets/screenshots/ubuntu-deposit-insertion.webp)

This earlier UI capture shows denomination controls and the live total
before deposit confirmation.

![Earlier Ubuntu UI displaying a confirmed 10 USD deposit and the resulting 2,000 USD balance](assets/screenshots/ubuntu-deposit-result.webp)

The result reports the amount, fees, updated balance and transaction
reference. The final UI refinements were validated separately in Phase 06.2.

## Windows update sequence

Phase 08.7 validated the actual upgrade from **1.1.0 to 1.1.1** on the
Windows test PC using the release service hosted on Ubuntu.

### 1. Baseline version

![French Windows welcome screen showing online status and version 1.1.0 up to date](assets/updates/windows-1.1.0-up-to-date.jpg)

The initial 1.1.0 client is installed, connected to the API and reports
that it is up to date before the newer release is published.

### 2. Automatic update detection

![English welcome screen offering update 1.1.1 while version 1.1.0 is installed](assets/updates/windows-1.1.1-detected.jpg)

After publication, the welcome screen offers the newer release without
requiring a banking login.

### 3. Verified release details

![Update manager displaying installed version 1.1.0, available version 1.1.1, 50.2 MiB MSI and verified manifest signature](assets/updates/windows-update-manifest-verified.jpg)

The update manager presents the package, release notes and the result of
RSA manifest-signature verification. The user can choose whether to
download the installer.

### 4. Download and integrity check complete

![Update manager displaying SHA-256 verified, ready to install and 100 percent](assets/updates/windows-update-sha256-verified.jpg)

The downloaded MSI has passed SHA-256 verification. The UI displays 100%
and enables the installation action. This screenshot records the end of
the download, not the intermediate network transfer.

### 5. Installation consent

![Confirmation dialog offering Install and close or Cancel, warning that the application closes before Windows Installer opens](assets/updates/windows-update-install-consent.jpg)

The application asks for consent and explains the shutdown and installer
handoff. There is no unattended installation or automatic application
restart.

### 6. New version after relaunch

![French welcome screen showing version 1.1.1 up to date with the client online](assets/updates/windows-1.1.1-up-to-date.jpg)

After installation and manual relaunch, the application reports 1.1.1
up to date and online. Phase 08.7 also reported successful Windows
Installer execution after shutdown, installer logs, temporary package
cleanup, duplicate-installation prevention and banking regression checks.

## Validation summary

| Scope | Reported result |
| --- | ---: |
| UI/UX acceptance after corrective work (Phase 06.2) | 77/77 |
| Windows MSI packaging (Phase 07.4) | Validated |
| Multi-client LAN deployment (Phase 07.5) | 10/10 |
| Real Windows upgrade (Phase 08.7) | 19/19 |
| Standard automated tests (Phase 08.6) | 525 passed |

The 525 tests consist of 350 ordinary Maven tests and 175 Laravel tests.
The separate integration-test milestone is documented in the
[validation record](smartatm-features-and-validation.md). Screenshots
illustrate the listed capabilities; they do not replace the acceptance
record or prove every individual test.

[Back to the project README](../README.md)
