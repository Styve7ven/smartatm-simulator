# Phase 08.5 - Secure desktop package transfer

Historical validation of the download-only phase. Phase 08.6 adds the separately confirmed installation handoff; see [the installation guide](smartatm-update-install.md).

## Scope

The Update Manager now offers Download / Télécharger, not Install. No MSI is
executed, Windows Installer is not invoked, the application is not restarted,
and the Maven version, release key, backend and packaging scripts are unchanged.
Installer execution and verbose installer logs belong to the next phase.

The existing ReleaseVerifier authenticates the manifest using the pinned RSA
public key. Only an AVAILABLE, newer release from the welcome screen may open
the download dialog. The transfer pins that exact release (old published versions
remain immutable on the server) and uses the existing configured API base URL:

`GET /api/v1/updates/releases/{version}/download`

The URL is built locally; there are no arbitrary download URLs, redirects,
banking authorization headers, cookies or session tokens. Existing HTTP LAN
configuration is supported for the demo; authenticated manifests and package
hashes protect package integrity, not transport confidentiality. Use HTTPS and
appropriate network controls outside the isolated demo.

## Transfer lifecycle

* The user explicitly chooses Download; only one transfer per dialog is allowed.
* The independent worker receives bytes into a unique temporary directory,
  initially `package.part`. The subscriber streams bounded chunks to disk,
  limits the received bytes to the signed length (maximum 512 MiB), checks an
  optional Content-Length, rejects redirects, non-200 responses, partial
  responses and non-identity encodings, and applies a five-second connection
  limit and a ten-minute total request/body deadline.
* The UI reports connection, real bytes received/total, percentage, verification,
  success or a localized rejection; progress notifications are throttled.
* After receipt, the actual file on disk is read and its size and SHA-256 are
  compared with the verified manifest. Only a match permits renaming to the
  exact signed MSI filename. A 100% transfer alone is not proof of verification.
* On a failure, the partial file is deleted and Retry / Réessayer starts a fresh
  transfer. Cancel / Annuler, Escape or closing the dialog interrupts the
  transfer and returns to the welcome screen. The verified file stays available
  until that dialog closes; hover over the success status to see its temporary
  path. Normal close, cancel and failure remove owned temporary files.
* Periodic update checks pause while the modal dialogue is visible, then resume
  on the welcome screen. The immutable, already verified release selected by
  the user is not silently replaced by a newer manifest during transfer.
* Abrupt process termination or disk errors can leave temporary files. Phase
  08.5 does not implement a persistent update cache or startup recovery. A future
  installer handoff must revalidate the ready package and own its cleanup.

## Local visual validation, no real MSI or backend required

From the repository root:

```bash
cd desktop
mvn clean test
mvn -q test-compile \
  org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath \
  -DincludeScope=test \
  -Dmdep.outputFile=target/update-preview-classpath.txt

CP="target/test-classes:target/classes:$(cat target/update-preview-classpath.txt)"

java -cp "$CP" com.smartatm.desktop.updates.UpdateManagerPreview fr
java -cp "$CP" com.smartatm.desktop.updates.UpdateManagerPreview en
java -cp "$CP" com.smartatm.desktop.updates.UpdateManagerPreview fr corrupt
```

The preview uses the production downloader and JavaFX dialog against a loopback
HTTP server. It signs a synthetic manifest with an ephemeral RSA key and serves
4 MiB of inert bytes at a controlled rate (about five seconds), not an executable
installer. The corrupt mode alters one byte after signing without changing the
declared size. Confirm that it reaches 100% transfer, then rejects the hash
and offers Retry. Close and rerun a normal preview and cancel mid-transfer.
Optionally inspect the temporary file path shown on success before closing;
the synthetic package is removed automatically at normal close.

The preview does not validate a production Windows installer or the real LAN.
Keep the existing version plan: publish the first complete updater baseline
1.1.0 and the higher 1.1.1 for the full Windows demonstration after the installer
handoff is implemented. Never republish different bytes under an existing release.

## Regression and commit

Fifteen new ordinary Maven tests cover streaming, progress, cleanup, chunked
transfer, tampering, short/oversized payloads, header mismatch, server errors,
redirect rejection, encoding/partial responses, invalid metadata, URI
validation, cancellation, body timeout and retry. The existing presentation
test now checks that the download action does not promise installation.

```bash
cd desktop
mvn test
cd ../backend
php artisan test
cd ..
git diff --check
```

Expected totals following the validated 08.4.01 baseline: 339 ordinary Maven
tests and 175 Laravel tests. No new dependency is required.
