# SmartATM Desktop Updates - Phase 08.2

## Scope and trust model

The local Laravel server distributes immutable Windows x64 MSI releases before bank-card authentication. The banking API and existing client version are unchanged. Publication is an operator-only Artisan command; there is no HTTP write endpoint. The default release catalog is empty.

The operator prepares a manifest for an actual, tested MSI from GitHub Actions, signs the exact JSON bytes with a trusted RSA private key outside the backend, and publishes the manifest, detached binary signature and MSI together. The server verifies the signature and copies the package to private local storage while verifying the signed byte length and SHA-256. Only then does it insert a release record. The next client phase must independently verify the exact signed manifest bytes with the pinned public key, compare the numeric version and verify the downloaded package before installation. Never trust a public key downloaded from the update endpoint or a hash transmitted without a valid signature.

This is a single-instance LAN demonstration, not a public production update service. HTTP can still be intercepted, blocked or replayed; a signature does not provide transport confidentiality or prove that the server's response is the newest release. Protect the signing key with encryption and restricted access; deploy trusted HTTPS before distributing to an untrusted network. Windows Authenticode signing, key rotation/revocation, freshness metadata, emergency rollback, distributed storage/locking, and orphan cleanup after an interrupted publication are not implemented in this phase. Do not publish an MSI based only on its filename: verify the actual build, version and SHA-256 against the CI artifact before signing. The detached release signature is not an Authenticode signature.

## Initialization

From the repository:

```bash
cd backend
php -m | grep -i openssl
php artisan config:clear
php artisan route:clear
php artisan migrate:status
php artisan migrate
php artisan route:list --path=api/v1/updates
```

The new migration only creates `desktop_releases`. Do not use `migrate:fresh` on a database with banking/demo data. Run automated tests against the existing isolated test database.

## API contract

Public read-only endpoints within the existing API v1 group:

* `GET /api/v1/updates/latest?platform=windows&arch=x64`: returns the standard success envelope. `data.release` is null if the catalog is empty; otherwise it contains exactly `manifest_base64` and `signature_base64` (standard padded Base64). The client must decode the manifest bytes, verify the signature, and only then parse the JSON. Each field in the signed manifest is untrusted until verified.
* `GET /api/v1/updates/releases/{version}/download`: returns the immutable MSI bytes for a published version. The client constructs this relative endpoint from the verified version and its own configured API base URL, never from an arbitrary server-provided download URL. Missing releases return 404; invalid targets on latest return 422; missing/unreadable packages return 503. Old published packages remain available while downloads finish. Check and download have separate per-IP rate limits.

Schema 1 example (the size and hash below are placeholders, not real package metadata):

```json
{
  "schema": 1,
  "product": "smartatm-desktop",
  "platform": "windows",
  "architecture": "x64",
  "version": "1.1.1",
  "filename": "SmartATM-1.1.1.msi",
  "size_bytes": 12345678,
  "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
  "notes": {
    "fr": "Corrections mineures.",
    "en": "Minor fixes."
  }
}
```

The signature is RSA PKCS#1 v1.5 with SHA-256 (Java `SHA256withRSA`). The original JSON bytes are stored as Base64 to preserve whitespace and UTF-8 bytes. Do not reserialize JSON before verification. Only numeric MSI-compatible versions are allowed, with major/minor at most 255 and patch at most 65535, no leading zeroes except zero itself. Versions must be increasing; duplicated/older publications are rejected. Version comparison uses numeric components. Signed notes are plain text in French and English, max 2000 UTF-8 bytes per language. The package limit is 512 MiB.

## Generate the signing key once

On a trusted signing machine, not in the repository or GitHub workflow:

```bash
umask 077
KEY_DIR="$HOME/.local/share/smartatm-signing"
mkdir -p "$KEY_DIR"
chmod 700 "$KEY_DIR"
# Run ONLY on first setup. Never replace the established key.
if [ -e "$KEY_DIR/release-private.pem" ] || [ -e "$KEY_DIR/release-public.pem" ]; then
  echo "Signing files already exist; reuse them, do not regenerate."
else
  openssl genpkey -algorithm RSA -aes-256-cbc \
    -pkeyopt rsa_keygen_bits:3072 -out "$KEY_DIR/release-private.pem" &&
  openssl pkey -in "$KEY_DIR/release-private.pem" -pubout \
    -out "$KEY_DIR/release-public.pem"
fi
```

Choose a strong passphrase; it is entered interactively. Back up the encrypted private key securely. Never upload/share it or add it to Git. Transfer **only** the public PEM to the backend host via a trusted channel; the later desktop build must pin the same public key using a trusted distribution path. If the signing machine and server are the same computer, retain the encrypted private key outside Laravel and do not change its restrictive permissions. The backend process needs access only to the public PEM and the private *package storage directory* (not to the signing key). For the present same-user Artisan development-server setup, this is automatic.

Set the absolute public key path in `backend/.env` (example; replace with your actual path):

```dotenv
SMARTATM_UPDATE_PUBLIC_KEY_PATH=/path/to/trusted/release-public.pem
```

Then run `php artisan config:clear` and restart the running Laravel server if necessary. Never put a private key in this config. Treat a missing/invalid public key as a publication failure.

## Publication example

Use a tested MSI that actually exists. For the initial catalog-only exercise, the existing 1.0.0 MSI can be used; this does not make current clients update-capable. When the update-capable client 1.1.0 has been installed and 1.1.1 built and tested, publish 1.1.1 the same way.

From repository root, adjust the installer path to match the artifact actually downloaded:

```bash
KEY_DIR="$HOME/.local/share/smartatm-signing"
MSI="$HOME/Downloads/SmartATM-1.0.0.msi"
mkdir -p "$HOME/smartatm-releases/1.0.0"
MANIFEST="$HOME/smartatm-releases/1.0.0/manifest.json"
SIGNATURE="$HOME/smartatm-releases/1.0.0/manifest.sig"

# After comparing the hash to the CI artifact's checksum:
sha256sum "$MSI"
python3 desktop/packaging/prepare-update-manifest.py "$MSI" "$MANIFEST" \
  --notes-fr "Version initiale de démonstration." \
  --notes-en "Initial demonstration release."

# Run only after prepare succeeds; do not overwrite an existing release.
openssl dgst -sha256 -sign "$KEY_DIR/release-private.pem" \
  -out "$SIGNATURE" "$MANIFEST"
openssl dgst -sha256 -verify "$KEY_DIR/release-public.pem" \
  -signature "$SIGNATURE" "$MANIFEST"

cd backend
php artisan smartatm:updates:publish "$MANIFEST" "$SIGNATURE" "$MSI"
```

If prepare or signing fails, STOP; do not publish. The helper deliberately refuses to overwrite an existing manifest. In a split signing/server context, copy the signed manifest, signature and same MSI to the server and run the publish command there. If publication is interrupted before insertion, an unreachable storage orphan may remain; no partial package has a public route. Never turn the storage directory into a public static directory.

From the LAN (replace the placeholder with the actual server IPv4 address):

```bash
LAN_SERVER_IP="REPLACE_WITH_UBUNTU_LAN_IP"
API_BASE_URL="http://${LAN_SERVER_IP}:8090/api/v1"

curl --fail-with-body \
  "$API_BASE_URL/updates/latest?platform=windows&arch=x64"

curl --fail --output /tmp/SmartATM-download-test.msi \
  "$API_BASE_URL/updates/releases/1.0.0/download"
sha256sum /tmp/SmartATM-download-test.msi
```

Compare the hash with the original MSI. Adjust the host and version if different. Do not install synthetic fixtures from feature tests.

## Regression validation

```bash
cd backend
php artisan test --filter=DesktopUpdateTest
php artisan test
cd ../desktop
mvn test
cd ..
git diff --check
```

Use the existing safe test DB configuration. The new feature tests cover empty catalogs, validation, exact signed bytes, public download, altered manifests/signatures/installer bytes, truncation, missing trust key, numeric ordering, duplicates/downgrades, missing packages and no HTTP publication. The desktop is untouched by this patch. Passing backend tests does not yet validate automatic client updates.

## Phase 08.3 integration decisions

Unify version metadata (currently the POM and Java APP_VERSION are separate). Check from the welcome screen before PIN authentication using asynchronous I/O; do not block normal login when the server is unavailable. Validate schema, product, target, signed version and filename, size, signature and hash on the desktop. Only offer a version strictly newer than the installed one. The client must hold the trusted public key independently of the endpoint. Do not install while a session, cash collection or uncertain transaction is active; use the existing secure shutdown lifecycle. Keep the per-user MSI scope and upgrade UUID unchanged. Keep the API override persistent outside the installation directory; packages must not silently redirect a deployed terminal to the wrong API.
