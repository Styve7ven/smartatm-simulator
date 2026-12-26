# Phase 08.4 - SmartATM Update Manager UI

Historical validation of Phase 08.4. The preview now performs a real loopback transfer in Phase 08.5; see [the current download guide](smartatm-update-download.md) for the updated behavior and test commands.

The welcome footer retains the existing status. A Details/Détails button is displayed only for a verified newer release. It opens an owned, window-modal JavaFX dialog with the exact signed filename, installed and offered version, localized release notes, package size, target architecture and manifest-signature status. The UI uses the existing banking theme.

The dialog is created only on the welcome screen without a selected card, active/residual session, shutdown or termination; duplicate dialogs are prevented. Periodic checks continue on the welcome screen; if the offered release changes or becomes unavailable, the details close. Leaving the welcome screen closes it. Closing the window, ESC or Later returns to the welcome screen. No background download, fake progress, package execution or forced update is introduced: 0% is displayed, downloading is explicitly marked as not enabled, and Download and install is disabled. A signed manifest is not a verified installer. Later phases will add actual transfer, package hashing and verbose events.

## Visual validation without building another MSI

This phase intentionally does not change the POM version (which may already be 1.0.2-SNAPSHOT in your checkout), publish a new release, change the trust key, or alter backend or banking code. Never rebuild a published version using different source for distribution. To avoid extra intermediate releases, use the test-only preview on Ubuntu. It verifies a synthetic manifest with an ephemeral key; it never writes an MSI, contacts a server, reads the production signing key or enters the real banking app. It is in src/test and is not in the production JAR.

From the repository:

```bash
cd desktop
mvn clean test
mvn -q test-compile \
  org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath \
  -DincludeScope=test \
  -Dmdep.outputFile=target/update-preview-classpath.txt

# French preview:
java -cp "target/test-classes:target/classes:$(cat target/update-preview-classpath.txt)" \
  com.smartatm.desktop.updates.UpdateManagerPreview fr

# English preview (after closing the previous window):
java -cp "target/test-classes:target/classes:$(cat target/update-preview-classpath.txt)" \
  com.smartatm.desktop.updates.UpdateManagerPreview en
```

The preview shows 1.0.1 -> 1.0.2, a fictional 84.4 MiB package and synthetic notes. It uses the exact production FXML, controller, CSS, dialog and presentation model. The preview is not evidence that production network/notification integration works; the actual signed release flow and new Details button will also be validated on Windows once the complete updater baseline is packaged. You may test the integration earlier by building a distinct new version and publishing a real, higher release, never reusing an immutable published version.

Resize the preview window/dialog, verify notes remain readable/scrollable, both language variants, focus on Later, disabled Download and install button, and close through Later/ESC/window close. On a real client, verify that no Details action appears for UP_TO_DATE, UNAVAILABLE, NOT_CONFIGURED or an unsupported platform, and no dialog is presented while banking.

## Regression tests

```bash
cd desktop
mvn test
cd ../backend
php artisan test
cd ..
git diff --check
```

Eight new presentation tests exercise localization, exact release data, version validation, non-available states, small package sizes, and the explicit disabled-transfer message.

Commit only the Phase 08.4 files. Keep the existing version progression: 1.1.0 for the first updater-complete baseline, followed by 1.1.1 for an actual remote installation demonstration.
