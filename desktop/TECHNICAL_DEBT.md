
# SmartATM Simulator - Technical Debt

## Purpose

This document tracks known limitations and deferred improvements
identified during the development of SmartATM Simulator.

The project follows an MVP-first approach. Non-blocking technical
improvements may be deferred when they do not compromise the
demonstration scope or the integrity of implemented transactions.

## Open Technical Debt

### TD-001 - Persistent Uncertain Transactions

Priority: High
Status: Deferred

The local reconciliation context for uncertain withdrawals and deposits
is currently maintained in memory.

A complete application restart may result in the loss of local
reconciliation context.

Future improvement:

- Introduce secure and persistent reconciliation records.
- Restore pending operations after application restart.
- Preserve original transaction identities and idempotency keys.

### TD-002 - Multiple Uncertain Operations

Priority: Medium
Status: Deferred

The current recovery workflow is designed around a single pending
operation per transaction service (withdrawal or deposit).
A unified registry of multiple unresolved operations is not implemented.

Future improvement:

- Introduce a persistent registry of unresolved operations.
- Support independent reconciliation of eligible operations.
- Maintain strict customer and session isolation.

### TD-003 - Virtual Cash Inventory

Priority: Medium
Status: Deferred

Virtual cash dispensing assumes unlimited availability of supported
banknote denominations. Virtual deposits do not update a persistent
ATM cash inventory.

Future improvement:

- Model ATM cash cassettes.
- Track available banknotes.
- Validate cash availability before withdrawal.
- Simulate cassette replenishment.
- Track accepted virtual deposits separately from dispensable cash.

### TD-004 - Uncollected Cash Recovery

Priority: High
Status: Deferred

Virtual cash collection is managed by the desktop workflow.

There is no persistent physical-style cash delivery or cash retraction
mechanism when the session expires or the application is interrupted
after a confirmed debit.

Future improvement:

- Introduce a persistent cash delivery lifecycle.
- Model uncollected cash and cash retraction.
- Define reversal and recovery rules.

### TD-005 - UI/UX Refinement

Priority: Low
Status: MVP scope completed; residual improvements deferred

Phase 06.2 completed the planned MVP interface refinement. The validated
changes include:

- Consistent branding, dark theme, spacing, and visual components.
- Clear keyboard focus and selected-card indicators.
- Compact banking menu, PIN, balance, withdrawal, and deposit layouts.
- Improved simulated banknotes with full inscriptions in the validated
  cash dispensing layout.
- Fixed transactional action bars and accessible cash collection.
- FR/EN verification, resizing checks, and regression validation.

The original 77 acceptance criteria and nine supplementary corrective
checks were validated. Further UI work is not required for the MVP
demonstration scope.

Remaining future improvement:

- Extend accessibility testing and assistive technology support.
- Review layouts for additional display sizes and scaling settings.
- Consider further visual refinements after MVP feedback.

The remaining improvements do not imply that a comprehensive accessibility
audit has been completed.

### TD-006 - Receipt Generation

Priority: Low
Status: Deferred

Transaction results and references are displayed on screen.

Future improvement:

- Generate virtual transaction receipts.
- Support optional PDF export.
- Simulate receipt printing.

### TD-007 - Application Distribution

Priority: Medium
Status: MVP scope completed; residual improvements deferred

Phase 07 delivered a native Linux app image, Debian package and Windows
x64 MSI with the Java runtime bundled, including installation and
multi-client LAN validation. The build scripts and Windows CI workflow
are available, and Phase 08.7 validated a real MSI upgrade.

Remaining future improvement:

- Extend packaging and installation validation to additional OS versions,
  architectures and clean environments.
- Revalidate Linux packages for subsequent releases.
- Document reproducible demonstration data initialization and configuration
  on additional machines.
- Add formal release retention, reproducibility and distribution procedures.

See [the release guide](../docs/smartatm-release-demo.md).

### TD-008 - Advanced Transaction History

Priority: Low
Status: Deferred

Transaction history currently displays the 20 most recent
authorized transactions, including withdrawals and deposits.

Future improvement:

- Full transaction history pagination.
- Filtering by date, currency, and transaction type.
- Transaction reference search.
- Statement export.

### TD-009 - Virtual Deposit Hardware Lifecycle

Priority: Medium
Status: Deferred

Cash insertion and denomination selection are simulated by the desktop
application. The MVP does not model physical note validation, escrow,
cash acceptance failures, or rejected banknote recovery.

Future improvement:

- Model a virtual cash acceptor and escrow lifecycle.
- Simulate invalid or rejected banknotes.
- Define persistent acceptance and recovery states independently of
  the banking transaction result.

### TD-010 - Update Trust, Transport and Release Lifecycle

Priority: High before deployment outside the isolated demo LAN
Status: MVP scope completed; production hardening deferred

The Phase 08 workflow authenticates signed release manifests with a
pinned RSA public key, verifies the exact downloaded size and SHA-256,
rejects downgrades and uses an explicit, guarded Windows Installer
handoff. Phase 08.7 validated the real upgrade from 1.1.0 to 1.1.1.

Remaining future improvement:

- Deploy trusted HTTPS for all API traffic, not just update downloads.
  HTTP on a trusted demonstration LAN does not protect PINs, tokens
  or other banking data from interception.
- Add explicit manifest freshness and replay/freeze protection,
  key rotation/revocation and an emergency recovery policy.
- Add Windows Authenticode signing and a controlled release approval
  process; detached manifest signing is not Authenticode.
- Add recovery and retention for abandoned staging directories and
  interrupted publication, and a supported rollback/recovery procedure.
- Strengthen multi-instance coordination and validate update behavior
  under interrupted installations and additional Windows configurations.
- Implement distributed storage/locking if the update service becomes
  multi-instance. Automatic updates currently target Windows x64 only.

Automatic rollback, reboot, application relaunch and unattended
installation are not implemented. The user authorizes installation,
and relaunches the upgraded client manually.

## Resolution Strategy

Technical debt will be reviewed after the first functional MVP.

Transaction integrity, authentication security, and protection of
confidential banking data remain mandatory throughout development.

Production deployment is outside the current simulator scope and
would require additional engineering and security validation.
