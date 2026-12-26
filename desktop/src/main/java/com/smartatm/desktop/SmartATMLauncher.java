package com.smartatm.desktop;

/**
 * Classpath entry point for the packaged desktop application.
 * The existing JavaFX application retains its normal lifecycle.
 */
public final class SmartATMLauncher {

    private static final String API_URL_PROPERTY = "smartatm.api.url";
    private static final String API_DEFAULT_URL_PROPERTY = "smartatm.api.default-url";
    private static final String API_URL_ENV = "SMARTATM_API_URL";

    private SmartATMLauncher() {
    }

    public static void main(String[] args) {
        // Explicit override > environment > packaged default > AppConfig fallback.
        if (System.getProperty(API_URL_PROPERTY) == null) {
            String apiUrl = System.getenv(API_URL_ENV);
            if (apiUrl == null || apiUrl.isBlank()) {
                apiUrl = System.getProperty(API_DEFAULT_URL_PROPERTY);
            }
            if (apiUrl != null && !apiUrl.isBlank()) {
                System.setProperty(API_URL_PROPERTY, apiUrl.strip());
            }
        }

        SmartATMApplication.main(args);
    }
}
