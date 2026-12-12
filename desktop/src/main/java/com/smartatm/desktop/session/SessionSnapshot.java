/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.session;

import java.util.Optional;

/**
 *
 * @author styve-ndabo
 */
public record SessionSnapshot(

        long generation,

        boolean present,

        boolean authenticated,

        boolean absoluteExpired,

        boolean idleExpired,

        long remainingSeconds,

        long idleRemainingSeconds

) {

    public Optional<SessionTerminationReason>
            terminationReason() {

        if (absoluteExpired) {

            return Optional.of(
                    SessionTerminationReason.SESSION_EXPIRED
            );
        }

        if (idleExpired) {

            return Optional.of(
                    SessionTerminationReason.INACTIVITY_TIMEOUT
            );
        }

        if (!authenticated) {

            return Optional.of(
                    SessionTerminationReason.SESSION_INVALID
            );
        }

        return Optional.empty();
    }

    public boolean isExpiringSoon(long thresholdSeconds) {

        return authenticated
                && Math.min(
                        remainingSeconds,
                        idleRemainingSeconds
                ) <= thresholdSeconds;
    }
}
