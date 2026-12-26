package com.smartatm.desktop.updates;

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
