package com.smartatm.desktop.updates;

/** Immutable metadata extracted from a verified schema 1 release manifest. */
public record ReleaseInfo(
        MsiVersion version,
        String filename,
        long sizeBytes,
        String sha256,
        String notesFr,
        String notesEn
) {}
