/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.updates;

/**
 *
 * @author styve-ndabo
 */

public record UpdateCheckResult(Status status, ReleaseInfo release) {
    public enum Status {
        UNSUPPORTED_PLATFORM, NOT_CONFIGURED, UP_TO_DATE, AVAILABLE, UNAVAILABLE
    }

    public UpdateCheckResult {
        if (status == null || (status == Status.AVAILABLE) != (release != null)) {
            throw new IllegalArgumentException("Invalid update check result");
        }
    }

    public static UpdateCheckResult of(Status status) {
        return new UpdateCheckResult(status, null);
    }

    public static UpdateCheckResult available(ReleaseInfo release) {
        return new UpdateCheckResult(Status.AVAILABLE, release);
    }
}
