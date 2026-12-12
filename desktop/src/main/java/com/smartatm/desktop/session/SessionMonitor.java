/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.session;

import com.smartatm.desktop.config.AppConfig;

import java.time.Duration;
import java.util.Objects;
import java.util.function.Consumer;

/**
 *
 * @author styve-ndabo
 */
public final class SessionMonitor {

    private final SessionManager sessionManager;

    private final long warningThresholdSeconds;

    private boolean running;

    public SessionMonitor(
            SessionManager sessionManager
    ) {

        this(
                sessionManager,
                AppConfig.SESSION_WARNING_THRESHOLD
        );
    }

    public SessionMonitor(
            SessionManager sessionManager,
            Duration warningThreshold
    ) {

        this.sessionManager =
                Objects.requireNonNull(sessionManager);

        Objects.requireNonNull(warningThreshold);

        if (warningThreshold.isNegative()) {

            throw new IllegalArgumentException(
                    "Warning threshold cannot be negative."
            );
        }

        this.warningThresholdSeconds =
                warningThreshold.toSeconds();
    }

    public void start() {

        running = true;
    }

    public void stop() {

        running = false;
    }

    public boolean isRunning() {

        return running;
    }

    public boolean isWarning(
            SessionSnapshot snapshot
    ) {

        return Objects.requireNonNull(snapshot)
                .isExpiringSoon(
                        warningThresholdSeconds
                );
    }

    public void tick(
            boolean protectedScreen,
            Consumer<SessionSnapshot> onUpdate,
            Consumer<SessionTerminationReason> onInvalid
    ) {

        Objects.requireNonNull(onUpdate);
        Objects.requireNonNull(onInvalid);

        if (!running || !protectedScreen) {

            return;
        }

        SessionSnapshot snapshot =
                sessionManager.snapshot();

        if (!snapshot.authenticated()) {

            onInvalid.accept(
                    snapshot.terminationReason()
                            .orElse(
                                    SessionTerminationReason
                                            .SESSION_INVALID
                            )
            );

            return;
        }

        onUpdate.accept(snapshot);
    }
}