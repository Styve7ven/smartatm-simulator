/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 *
 * @author styve-ndabo
 */

/**
 * 
 * Nous utilisons un record Java pour représenter les données JSON retournées par Laravel.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HealthResponse(String application, String version, String status, String database, String timestamp) {
    public boolean isOnline() {
        return "online".equalsIgnoreCase(status)
                && "connected".equalsIgnoreCase(database);
    }
}
