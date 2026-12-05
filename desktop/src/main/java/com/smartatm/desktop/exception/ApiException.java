/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.exception;

import java.util.List;
import java.util.Map;

/**
 *
 * @author styve-ndabo
 */
public final class ApiException extends RuntimeException {

    private final int statusCode;
    private final String code;
    private final Map<String, List<String>> errors;

    public ApiException(
            int statusCode,
            String code,
            String message,
            Map<String, List<String>> errors
    ) {
        super(message);

        this.statusCode = statusCode;
        this.code = code;
        this.errors = errors == null
                ? Map.of()
                : Map.copyOf(errors);
    }

    public ApiException(
            int statusCode,
            String code,
            String message,
            Throwable cause
    ) {
        super(message, cause);

        this.statusCode = statusCode;
        this.code = code;
        this.errors = Map.of();
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getCode() {
        return code;
    }

    public Map<String, List<String>> getErrors() {
        return errors;
    }

    public boolean isUnauthorized() {
        return statusCode == 401;
    }

    public boolean isForbidden() {
        return statusCode == 403;
    }

    public boolean isNetworkError() {
        return statusCode == 0;
    }
}
