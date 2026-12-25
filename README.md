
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
- Transaction confirmation
- Automatic balance synchronization
- Secure transaction history
- Consultation of the 20 latest transactions
- Multi-currency transaction history
- Transaction history refresh and network error recovery

### Transaction Reliability

- Idempotent withdrawal requests
- Duplicate debit prevention
- Database transaction rollback
- Network failure handling
- Uncertain transaction reconciliation
- Protection against stale session responses

### Virtual ATM Experience

- Animated virtual cash dispensing
- Banknote denomination calculation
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

The latest validated withdrawal milestone includes:

| Test suite | Passed tests |
|---|---:|
| Laravel backend | 126 |
| Java desktop unit and service tests | 242 |
| Java desktop integration tests | 9 |
| Total | 377 |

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
- [ ] Virtual cash deposit
- [ ] Final UI/UX improvements
- [ ] Application packaging and distribution

## Development Approach

The project follows an MVP-first development strategy, prioritizing
functional delivery, transaction integrity, security, and maintainability.

Non-blocking improvements and known limitations are documented in
[TECHNICAL_DEBT.md](desktop/TECHNICAL_DEBT.md).

## Disclaimer

SmartATM Simulator is an educational and demonstration project.

It does not connect to real banking networks or dispense physical cash.
It is not intended for production banking environments.

## Author

Styve Ndabo

Software Engineer | Java & Laravel Developer
