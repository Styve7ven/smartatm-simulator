package com.smartatm.desktop.updates;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Localized, read-only projection of an available verified release. */
public record UpdatePresentation(
        MsiVersion installedVersion,
        ReleaseInfo release,
        boolean french
) {
    public UpdatePresentation {
        Objects.requireNonNull(installedVersion);
        Objects.requireNonNull(release);
        if (release.version() == null || release.version().compareTo(installedVersion) <= 0 || release.sizeBytes() <= 0) {
            throw new IllegalArgumentException("No newer release to present");
        }
    }

    public static Optional<UpdatePresentation> from(
            String installed, UpdateCheckResult result, boolean french) {
        if (result == null || result.status() != UpdateCheckResult.Status.AVAILABLE) {
            return Optional.empty();
        }
        try {
            return Optional.of(new UpdatePresentation(MsiVersion.parse(installed), result.release(), french));
        } catch (IllegalArgumentException error) {
            return Optional.empty();
        }
    }

    public String title() {
        return french ? "Une mise à jour est disponible" : "An update is available";
    }

    public String installedLabel() {
        return french ? "Version installée" : "Installed version";
    }

    public String availableLabel() {
        return french ? "Nouvelle version" : "New version";
    }

    public String packageLabel() {
        return french ? "Installateur" : "Installer";
    }

    public String notesLabel() {
        return french ? "Notes de version" : "Release notes";
    }

    public String notes() {
        return french ? release.notesFr() : release.notesEn();
    }

    public String verificationLabel() {
        return french ? "Signature du manifeste vérifiée" : "Manifest signature verified";
    }

    public String status() {
        return french
                ? "Téléchargement non activé dans cette version de test."
                : "Downloading is not enabled in this test version.";
    }

    public String laterLabel() {
        return french ? "Plus tard" : "Later";
    }

    public String downloadLabel() {
        return french ? "Télécharger et installer" : "Download and install";
    }

    public String formattedSize() {
        long bytes = release.sizeBytes();
        if (bytes < 1024) {
            return bytes + (french ? " o" : " B");
        }
        double divisor = bytes < 1048576 ? 1024.0 : 1048576.0;
        String unit = bytes < 1048576 ? (french ? "Kio" : "KiB") : (french ? "Mio" : "MiB");
        return String.format(french ? Locale.FRANCE : Locale.US, "%.1f %s", bytes / divisor, unit);
    }
}
