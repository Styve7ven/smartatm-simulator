/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.session;

/**
 *
 * @author styve-ndabo
 */
public enum TokenRevocationStatus {

    CONFIRMED,

    NOT_REQUIRED,

    ALREADY_UNUSABLE,

    UNCONFIRMED;

    public boolean isAcceptableForShutdown() {

        return this != UNCONFIRMED;
    }
}