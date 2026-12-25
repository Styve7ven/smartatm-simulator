
# SmartATM Simulator

SmartATM Simulator is a desktop banking application that simulates
essential Automated Teller Machine (ATM) operations through a JavaFX
interface connected to a Laravel REST API.

The project demonstrates desktop application development, secure API
integration, transactional consistency, asynchronous communication,
and automated software testing.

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
- Responsive desktop layouts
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

## Automated Testing

Validation results for the cash deposit milestone:

| Test suite | Passed | Skipped |
|---|---:|---:|
| Laravel backend (911 assertions) | 162 | 0 |
| Java desktop ordinary tests | 299 | 0 |
| Java desktop integration tests (standard run) | 0 | 9 |
| Total (standard validation) | 461 | 9 |

The standard Maven test run completed successfully with no failures
or errors. The nine integration tests require a separate run with
the test environment enabled and a running backend API.

A separate integration test run successfully passed all nine tests,
bringing the total number of validated tests to 470.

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

## Development Roadmap

- [x] Backend authentication
- [x] Desktop banking infrastructure
- [x] Secure desktop authentication
- [x] Balance consultation
- [x] Cash withdrawal and virtual cash dispensing
- [x] Transaction history
- [x] Virtual cash deposit
- [ ] Final UI/UX improvements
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
