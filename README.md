
# SmartATM Simulator

SmartATM Simulator is a desktop banking application that simulates
essential Automated Teller Machine (ATM) operations through a JavaFX
interface connected to a Laravel REST API.

The project demonstrates desktop application development, secure API
integration, transactional consistency, asynchronous communication,
and automated software testing.

**MVP status:** core banking workflows and desktop UI/UX validation are
complete. Application packaging and distribution remain pending.

## Architecture

```text
JavaFX Desktop Application
            |
       REST / JSON
            |
       Laravel API
            |
       MySQL Database
```

The desktop application manages user interaction and virtual ATM
operations, while the backend handles authentication, banking rules,
account balances, and transaction persistence.

## Technology Stack

### Desktop

- Java 21
- JavaFX 21
- Maven
- Java HTTP Client
- Jackson
- JUnit 5

### Backend

- PHP
- Laravel
- Laravel Sanctum
- MySQL
- PHPUnit

## Implemented Features

### Authentication and Security

- Virtual bank card insertion
- PIN authentication
- Token-based authentication
- Session expiration and inactivity monitoring
- Secure logout
- Protected banking screens
- Secure application shutdown

### Banking Operations

- Multi-currency account support (USD and CDF)
- Account balance consultation
- Cash withdrawal
- Predefined and custom withdrawal amounts
- Withdrawal amount and denomination validation
- Virtual cash deposit
- Banknote selection and deposit amount validation
- Deposit confirmation and account credit
- Transaction confirmation
- Automatic balance synchronization
- Secure transaction history
- Consultation of the 20 latest transactions
- Unified multi-currency history of withdrawals and deposits
- Signed transaction amounts with visually distinct credits and debits
- Transaction history refresh and network error recovery

### Transaction Reliability

- Idempotent withdrawal and deposit requests
- Duplicate debit and duplicate credit prevention
- Database transaction rollback
- Network failure handling
- Reconciliation of uncertain withdrawals and deposits
- Recovery of eligible pending operations after reauthentication
  during the same application process
- Protection against stale session responses

### Virtual ATM Experience

- Animated virtual cash dispensing
- Banknote denomination calculation
- Virtual cash insertion with banknote quantities and live totals
- Cash collection confirmation
- Transaction reference display
- Consistent dark theme, branding, headers, footers, and focus states
- Visual card selection with a fixed action bar
- Horizontal PIN entry layout with on-screen and physical keyboard input
- Two-by-two banking operation menu with USD and CDF balance cards
- Compact withdrawal and deposit layouts with fixed amount summaries
- Horizontal cash dispensing layout with an accessible collection action
- Session and inactivity indicators with expiration warnings
- Responsive desktop layouts validated at 1920 x 1080, 1366 x 768,
  and reduced window sizes
- French and English interfaces

## Getting Started

### Prerequisites

- Java Development Kit 21
- Maven
- PHP and Composer
- MySQL
- Docker, when using the containerized database environment

### Backend

Navigate to the backend directory and install Composer dependencies.

Configure the Laravel environment and MySQL connection using the
project's local environment configuration.

Apply the database migrations and initialize the banking demonstration
data before starting the API.

```bash
cd backend
composer install
php artisan migrate
php artisan serve
```

### Desktop

Ensure the backend API is running and the desktop API configuration
matches its address.

```bash
cd desktop
mvn clean javafx:run
```

## Demonstration Walkthrough

Use the application's configured demonstration cards and PINs.

1. Select a virtual card and authenticate with its demonstration PIN.
2. Review the USD and CDF account balances.
3. Withdraw a supported amount, confirm it, and collect the virtual notes.
4. Deposit virtual notes into either currency account.
5. Review the updated balances and latest transactions.
6. End the session and verify that the card is ejected.

The same banking workflows are available in French and English.
All cash and accounts used in the demonstration are simulated.

## Automated Testing

Historical standard-run results at the Phase 05 cash deposit milestone:

| Test suite | Passed | Skipped |
|---|---:|---:|
| Laravel backend (911 assertions) | 162 | 0 |
| Java desktop ordinary tests | 299 | 0 |
| Java desktop integration tests (standard run) | 0 | 9 |
| Total (standard validation) | 461 | 9 |

The Phase 05 standard Maven test run completed successfully with no
failures or errors. The nine integration tests require a separate run
with the test environment enabled and a running backend API.

A separate integration test run successfully passed all nine tests.
Together with the Phase 05 standard validation, this brought the
historical total number of validated automated tests to 470.

The latest Phase 06.2.E.01 standard Maven run also passed all 299
ordinary desktop tests. No additional Maven dependencies were introduced
during the validated UI/UX improvements. The historical backend results
are not a new backend test run; integration tests are not counted as
passed by the standard run.

Use a dedicated test database when running backend tests, so the
demonstration database is not affected.

Run backend tests with:

```bash
cd backend
php artisan test
```

Run the standard desktop test suite with:

```bash
cd desktop
mvn clean test
```

## UI/UX Validation

Phase 06.2 manual acceptance results (26 December 2026):

| Phase | Scope | Validated |
|---|---|---:|
| 06.2.A | Shared design system and regression checks | 13/13 |
| 06.2.B | Banking menu layout | 14/14 |
| 06.2.C | PIN and balance screens | 16/16 |
| 06.2.D | Virtual cash workflows and resizing | 19/19 |
| 06.2.E | Card selection and transaction layout compactness | 15/15 |
| **Total** | **Original acceptance criteria** | **77/77** |

The Phase 06.2.E.01 corrective validation passed all nine of its
additional checks and resolved the remaining Phase 06.2.E criterion.
These manual acceptance checks are separate from automated test counts.

The final withdrawal and deposit forms, their fixed summaries, and the
cash collection action were verified as accessible in a standard window.
The reported validation also covers FR/EN, session expiration, virtual
banknote operations, and resizing. No functional regression was reported.

## Development Roadmap

- [x] Backend authentication
- [x] Desktop banking infrastructure
- [x] Secure desktop authentication
- [x] Balance consultation
- [x] Cash withdrawal and virtual cash dispensing
- [x] Transaction history
- [x] Virtual cash deposit
- [x] Final MVP UI/UX improvements
- [ ] Application packaging and distribution

## Development Approach

The project follows an MVP-first development strategy, prioritizing
functional delivery, transaction integrity, security, and maintainability.

Non-blocking improvements and known limitations are documented in
[TECHNICAL_DEBT.md](desktop/TECHNICAL_DEBT.md).

## Disclaimer

SmartATM Simulator is an educational and demonstration project.

It does not connect to real banking networks or accept or dispense
physical cash. All banknotes and banking operations are simulated.
It is not intended for production banking environments.

## Author

Styve Ndabo

Software Engineer | Java & Laravel Developer
