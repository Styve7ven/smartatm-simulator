/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.service;


import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.dto.HealthResponse;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class HealthService {
    
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    
    public HealthService() {

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(AppConfig.CONNECT_TIMEOUT)
                .build();

        this.objectMapper = new ObjectMapper();
    }

    public CompletableFuture<HealthResponse> checkHealth() {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        AppConfig.API_BASE_URL + "/health"
                ))
                .timeout(AppConfig.REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .GET()
                .build();

        return httpClient.sendAsync(
                request,
                HttpResponse.BodyHandlers.ofString()
        ).thenApply(response -> {

            if (response.statusCode() != 200) {
                throw new CompletionException(
                    new IllegalStateException(
                        "API returned HTTP "
                        + response.statusCode()
                    )
                );
            }

            try {
                return objectMapper.readValue(
                        response.body(),
                        HealthResponse.class
                );

            } catch (Exception exception) {
                throw new CompletionException(exception);
            }
        });
    }
}
