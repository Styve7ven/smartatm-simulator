/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.session;

import java.util.Objects;

/**
 *
 * @author styve-ndabo
 */
public record SessionTerminationResult(

        SessionTerminationReason reason,

        TokenRevocationStatus revocationStatus

) {

    public SessionTerminationResult {

        Objects.requireNonNull(reason);

        Objects.requireNonNull(revocationStatus);
    }

    public boolean remoteRevocationConfirmed() {

        return revocationStatus
                == TokenRevocationStatus.CONFIRMED;
    }

    public boolean isAcceptableForShutdown() {

        return revocationStatus
                .isAcceptableForShutdown();
    }
}
