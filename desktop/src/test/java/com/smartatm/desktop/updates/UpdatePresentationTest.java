package com.smartatm.desktop.updates;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UpdatePresentationTest {
    private static UpdateCheckResult available(String version, long bytes) {
        return UpdateCheckResult.available(new ReleaseInfo(MsiVersion.parse(version),
                "SmartATM-" + version + ".msi", bytes, "a".repeat(64),
                "Corrections et améliorations.", "Fixes and improvements."));
    }

    @Test
    void frenchDetailsUseSignedNotesAndLocalizedSize() {
        var view = UpdatePresentation.from("1.0.1", available("1.0.2", 88473600), true).orElseThrow();
        assertEquals("Une mise à jour est disponible", view.title());
        assertEquals("Corrections et améliorations.", view.notes());
        assertEquals("84,4 Mio", view.formattedSize());
        assertEquals("Signature du manifeste vérifiée", view.verificationLabel());
        assertEquals("Plus tard", view.laterLabel());
    }

    @Test
    void englishDetailsUseSignedNotesAndLocalizedSize() {
        var view = UpdatePresentation.from("1.0.1", available("1.0.2", 88473600), false).orElseThrow();
        assertEquals("An update is available", view.title());
        assertEquals("Fixes and improvements.", view.notes());
        assertEquals("84.4 MiB", view.formattedSize());
        assertEquals("Manifest signature verified", view.verificationLabel());
        assertEquals("Later", view.laterLabel());
    }

    @Test
    void presentationUsesTheExactVerifiedRelease() {
        var result = available("1.1.10", 1024);
        var view = UpdatePresentation.from("1.1.9", result, false).orElseThrow();
        assertSame(result.release(), view.release());
        assertEquals("1.1.9", view.installedVersion().toString());
        assertEquals("SmartATM-1.1.10.msi", view.release().filename());
    }

    @Test
    void equalAndOlderVersionsCannotOpenDetails() {
        assertTrue(UpdatePresentation.from("1.0.2", available("1.0.2", 100), true).isEmpty());
        assertTrue(UpdatePresentation.from("1.0.2", available("1.0.1", 100), true).isEmpty());
    }

    @Test
    void invalidOrMissingInstalledVersionCannotOpenDetails() {
        assertTrue(UpdatePresentation.from("unknown", available("1.0.2", 100), true).isEmpty());
        assertTrue(UpdatePresentation.from(null, available("1.0.2", 100), true).isEmpty());
    }

    @Test
    void nonAvailableStatusesNeverExposeDetails() {
        for (var status : UpdateCheckResult.Status.values()) {
            if (status != UpdateCheckResult.Status.AVAILABLE) {
                assertTrue(UpdatePresentation.from("1.0.1", UpdateCheckResult.of(status), true).isEmpty());
            }
        }
        assertTrue(UpdatePresentation.from("1.0.1", null, true).isEmpty());
    }

    @Test
    void formatsSmallPackagesWithoutRoundingToZeroMiB() {
        var small = UpdatePresentation.from("1.0.1", available("1.0.2", 500), true).orElseThrow();
        assertEquals("500 o", small.formattedSize());
        var kilo = UpdatePresentation.from("1.0.1", available("1.0.2", 1536), false).orElseThrow();
        assertEquals("1.5 KiB", kilo.formattedSize());
    }

    @Test
    void explicitlyDisclosesDownloadNotEnabled() {
        var result = available("1.0.2", 1024);
        assertTrue(UpdatePresentation.from("1.0.1", result, true).orElseThrow().status()
                .contains("non activé"));
        assertTrue(UpdatePresentation.from("1.0.1", result, false).orElseThrow().status()
                .contains("not enabled"));
    }
}
