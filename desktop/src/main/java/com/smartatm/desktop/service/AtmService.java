/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.dto.AtmDto;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 *
 * @author styve-ndabo
 */
public final class AtmService {

    private final ApiClient apiClient;

    public AtmService(ApiClient apiClient) {
        this.apiClient = Objects.requireNonNull(apiClient);
    }

    public CompletableFuture<AtmDto> getStatus() {

        return getStatus(AppConfig.TERMINAL_ID);
    }

    public CompletableFuture<AtmDto> getStatus(
            String terminalCode
    ) {

        String encoded = URLEncoder.encode(
                terminalCode,
                StandardCharsets.UTF_8
        );

        return apiClient.get(
                "atm/status?terminal_code=" + encoded,
                null,
                new TypeReference<ApiResponse<AtmDto>>() {}
        ).thenApply(response -> {

            if (response == null
                    || response.data() == null) {

                throw new ApiException(
                        200,
                        "INVALID_RESPONSE",
                        "Missing ATM status.",
                        Map.of()
                );
            }

            return response.data();
        });
    }

    public CompletableFuture<Boolean> isOperational() {

        return getStatus()
                .thenApply(AtmDto::operational);
    }
}
