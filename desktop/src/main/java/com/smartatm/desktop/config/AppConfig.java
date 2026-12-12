/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.config;

import java.time.Duration;
/**
 *
 * @author styve-ndabo
 */

/**
 * Nous centralisons ici les paramètres de l'application pour éviter de disperser les URL et autres constantes dans les contrôleurs.
*/

public class AppConfig {
    public static final String APP_NAME =
            "SmartATM Simulator";

    public static final String APP_VERSION =
            "1.0.0";

    public static final String TERMINAL_ID =
            "ATM-001";

    public static final String API_BASE_URL =
            System.getProperty(
                "smartatm.api.url",
                "http://127.0.0.1:8090/api/v1"
            );

    public static final Duration CONNECT_TIMEOUT =
            Duration.ofSeconds(5);

    public static final Duration REQUEST_TIMEOUT =
            Duration.ofSeconds(10);

    public static final int HEALTH_CHECK_INTERVAL = 10;

    public static final Duration SHUTDOWN_TIMEOUT =
        Duration.ofSeconds(22);

    public static final Duration SESSION_MONITOR_INTERVAL =
        Duration.ofSeconds(1);

    public static final Duration SESSION_WARNING_THRESHOLD =
            Duration.ofSeconds(30);

    private AppConfig() {
    }
}
