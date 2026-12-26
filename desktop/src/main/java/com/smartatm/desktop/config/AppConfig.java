/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.config;

import java.time.Duration;
import java.io.IOException;
import java.util.Properties;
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
            readBuildVersion();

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

    private static String readBuildVersion() {
        try (var resource = AppConfig.class.getResourceAsStream("version.properties")) {
            if (resource != null) {
                Properties properties = new Properties();
                properties.load(resource);
                String version = properties.getProperty("version", "").replaceFirst("-SNAPSHOT$", "");
                if (version.matches("[0-9]+\\.[0-9]+\\.[0-9]+")) {
                    return version;
                }
            }
        } catch (IOException | IllegalArgumentException ignored) {
            // A missing build version disables update checks, not banking.
        }
        return "unknown";
    }

    private AppConfig() {
    }
}
