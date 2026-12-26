/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.updates;

/**
 *
 * @author styve-ndabo
 */

/** Immutable metadata extracted from a verified schema 1 release manifest. */
public record ReleaseInfo(
        MsiVersion version,
        String filename,
        long sizeBytes,
        String sha256,
        String notesFr,
        String notesEn
) {}
