# SmartATM backend

The Laravel REST API owns authentication, authorization, banking rules,
transaction persistence and the optional signed Windows-release catalog.

[Project overview](../README.md) · [Visual demonstration](../docs/smartatm-visual-demo.md) ·
[Release guide](../docs/smartatm-release-demo.md)

## Local demonstration setup

Use a **new, dedicated demonstration database** with synthetic data.
Do not point this procedure at a production database or an existing
banking installation. These commands assume a Linux/Ubuntu development
host and an available TCP port 8090.

### 1. Requirements

- PHP and Composer satisfying [composer.json](composer.json), including PDO MySQL.
- MySQL 8.4, either installed locally or provided through Docker Compose.
- Git and curl for the commands below.

The desktop installer includes its own Java runtime. JDK 21 and Maven
are required only when running or building the desktop from source.

### 2. Prepare MySQL

From the repository root, if using the existing MySQL Compose service:

```bash
test -f .env || cp .env.example .env
```

Edit the root `.env`: replace both `CHANGE_ME` placeholders in
`MYSQL_ROOT_PASSWORD` and `MYSQL_PASSWORD` with distinct local-only
passwords. Keep the dedicated database and user names or choose new ones.
Do not commit the resulting file.

```bash
docker compose up -d mysql
docker compose ps
```

Wait for MySQL to become healthy. The Compose service maps container
port 3306 to host **127.0.0.1:3307**; it does not need to be reachable
from desktop clients. Do not remove existing volumes to resolve a
credential mismatch. If that port is occupied or a database was already
initialized with different credentials, use a dedicated local MySQL
instance or resolve the configuration before proceeding.

If using a locally installed MySQL server instead, create a dedicated
empty schema and a restricted database user; use their actual connection
parameters in step 3.

### 3. Configure Laravel

From the repository root:

```bash
cd backend
test -f .env || cp .env.example .env
composer install
```

Edit `backend/.env` (a separate file from the root Compose environment).
Set `APP_ENV=local`. For the Compose service, use:

```dotenv
DB_CONNECTION=mysql
DB_HOST=127.0.0.1
DB_PORT=3307
DB_DATABASE=smartatm_db
DB_USERNAME=smartatm_user
DB_PASSWORD=YOUR_LOCAL_MYSQL_PASSWORD
```

Replace the illustrative password with the value chosen in step 2.
Change the database/user/port if you selected different local parameters.
Leave `SMARTATM_UPDATE_PUBLIC_KEY_PATH` blank for an ordinary banking demo
unless you have intentionally configured the signed release service.

On a new environment with an empty `APP_KEY`, create its application key
once. Never replace an existing working key just to relaunch the demo.

```bash
php artisan key:generate
```

After confirming that the configured database is the new dedicated demo
database, create its tables and run the default guarded seeder:

```bash
php artisan migrate --seed
php artisan serve --host=127.0.0.1 --port=8090
```

Do not use `migrate:fresh`, `db:wipe` or a destructive reset as a setup
shortcut. The default DatabaseSeeder restricts demo data creation to
local and testing environments.

In another terminal, verify that the API is reachable and that its
database status is connected:

```bash
curl --fail http://127.0.0.1:8090/api/v1/health
```

### 4. Try the desktop client

Download the [v1.1.2 public release](https://github.com/Styve7ven/smartatm-simulator/releases/tag/v1.1.2) or run the desktop
module from source. For a client on the same host, its default API base
URL is `http://127.0.0.1:8090/api/v1`.

For Windows or Linux on another machine, configure the actual LAN base
URL after following the [controlled LAN setup](../docs/smartatm-release-demo.md);
the localhost launch command above is not remotely reachable.

With the default demo seeder, select the active simulated card ending in
`0001` and use its **demo-only PIN 1234**. These values are fictional test
credentials in [BankingDemoSeeder.php](database/seeders/BankingDemoSeeder.php),
not real bank cards or real account credentials. Use only an isolated
demonstration environment.

Try a balance consultation, withdrawal, deposit, history and logout.
The API is not publicly hosted as part of the GitHub release.

## Tests

From `backend/`, configure a dedicated test database/environment before
running:

```bash
php artisan test
```

Do not run database-resetting tests against a valuable database.
The [validation record](../docs/smartatm-features-and-validation.md)
distinguishes standard test-suite results from manual acceptance and
integration-test milestones.

## Optional signed Windows update service

The GitHub public release and the Laravel update catalog are separate.
To configure a private demonstration release service, follow
[release catalog and signing](../docs/smartatm-desktop-updates.md).
Never put private signing keys or live secrets in Git.

This project is an educational simulator, not a production banking
service. See [scope and limitations](../README.md#scope-and-limitations).
