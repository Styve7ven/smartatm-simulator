/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.session;

/**
 *
 * @author styve-ndabo
 */
public enum SessionTerminationReason {

    USER_LOGOUT,

    CARD_EJECTED,

    SESSION_EXPIRED,

    INACTIVITY_TIMEOUT,

    SESSION_INVALID,

    APPLICATION_CLOSED,

    SECURITY_ERROR
}
