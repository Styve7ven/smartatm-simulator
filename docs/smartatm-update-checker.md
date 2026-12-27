# Phase 08.3 - SmartATM Update Checker

## Scope

Windows x64 clients check the same configured Laravel API base URL at the welcome screen, independently of the banking client's health, navigation and authentication. Checks do not block insertion of a card, run in the background, have a 10-second deadline, reject HTTP redirects, share in-flight work, and cache a result for 30 seconds. The welcome screen checks again every 60 seconds and discards late results after navigation or shutdown. Unsupported platforms do not make update requests.

The footer shows a localized status (FR/EN). Only a correctly signed, supported and strictly newer package is announced. A missing trusted key, malformed response or unreachable server does not prevent banking. This phase does not download or install a package.

## Trust key setup (once, before a Windows build)

Use the RSA **public key** that was used to configure the backend in Phase 08.2. The example path assumes the Phase 08.2 setup instructions. Adjust if your public key was written elsewhere. No private key, passphrase or server-fetched key should be included in the client.

From the repository root:

```bash
KEY_DIR="$HOME/.local/share/smartatm-signing"
DEST="desktop/src/main/resources/com/smartatm/desktop/updates"
mkdir -p "$DEST"
# -pubin requires a public key. Do not change the established signing key.
openssl pkey -pubin -in "$KEY_DIR/release-public.pem" -pubout \
  -out "$DEST/release-public.pem"
grep -q '^-----BEGIN PUBLIC KEY-----$' "$DEST/release-public.pem"
openssl pkey -pubin -in "$DEST/release-public.pem" -outform DER | sha256sum
openssl pkey -pubin -in "$KEY_DIR/release-public.pem" -outform DER | sha256sum
```

The two fingerprints must match (also compare with the public key configured on the server). Commit this public PEM alongside the patch so the trusted key is included in CI-built JARs. It is intentionally not supplied in the patch; trust belongs to the operator. Missing/invalid key on Windows produces "Updates not configured" and no update network request. Private keys remain encrypted, outside Git and outside the app. Do not regenerate or rotate the key as part of an ordinary build.

The verifier accepts only schema 1, target windows/x64, RSA 2048-8192, SHA256withRSA and the exact signed manifest bytes. It checks the canonical numeric MSI version, exact filename, byte limit and SHA-256 format, and parses both FR/EN note fields. Response body limit is 32 KiB even if the server does not send Content-Length. A verified manifest is not equivalent to a verified installer: installer bytes are not fetched in this phase. The trust anchor does not fix HTTP interception, replay/freeze or availability; use HTTPS and production freshness/key-management measures before deploying to untrusted networks.

## Version source of truth

The Maven POM is the desktop version authority. Maven filters only `com/smartatm/desktop/config/version.properties`; all other resources, including the key, are copied without filtering. AppConfig reads this version and strips the build's optional -SNAPSHOT suffix, as the existing MSI packaging script does. Missing build metadata disables checks ("unknown"). The backend version remains independent.

The patch uses 1.0.1-SNAPSHOT for detection-only tests. 1.1.0 remains reserved for the first complete updater baseline.

## Automated validation

```bash
cd desktop
mvn clean test
cd ..
git diff --check
```

New tests use temporary in-memory RSA keys and local loopback HTTP servers; they do not depend on the real server, private signing key, Windows OS or actual installable MSI. No external dependencies are added.

## Windows demonstration

1. Build the 1.0.1 MSI through the existing GitHub workflow with the real LAN API URL (for example `http://LAN_SERVER_IP:8090/api/v1`, replacing LAN_SERVER_IP with the real server IPv4 address), after committing the public key. Install locally on the test PC.
2. If the existing published release is 1.0.0, the footer indicates "Up to date" on this client. Verify FR/EN and that login, withdrawals and deposits still work.
3. To exercise a *real* newer release, build a separate detection-only 1.0.2 MSI by changing only the POM version from 1.0.1-SNAPSHOT to 1.0.2-SNAPSHOT (commit/push for CI). Test the actual artifact first. Publish the real 1.0.2 MSI using the manifest/signature process in docs/smartatm-desktop-updates.md, with a release note indicating a detection-only test. Do not publish dummy files to the real catalog. Do not install this test package solely to run the detection test.
4. Reopen the 1.0.1 client (or wait for the next 60-second welcome-screen check). It should display "Update available: v1.0.2" but not offer installation at this stage. Switching languages translates the status; entering a banking session is unaffected.
5. Stop/restart the LAN test API if it is safe to do so. Confirm checks fail without crashing or showing an unverified update. The existing health check still controls banking availability independently.
6. The later complete baseline is 1.1.0, followed by 1.1.1 for actual remote installation. Do not reuse already-published versions or install older packages.

No changes to Laravel, existing MSI upgrade UUID, install scope, dependencies, or business logic are needed.
