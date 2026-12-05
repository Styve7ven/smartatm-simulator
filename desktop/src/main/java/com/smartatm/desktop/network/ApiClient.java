/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.network;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.exception.ApiException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 *
 * @author styve-ndabo
 */
public final class ApiClient {

    private final URI baseUri;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public ApiClient(String baseUrl) {

        Objects.requireNonNull(baseUrl);

        this.baseUri = URI.create(
                baseUrl.endsWith("/")
                        ? baseUrl
                        : baseUrl + "/"
        );

        if (!"http".equalsIgnoreCase(baseUri.getScheme())
                && !"https".equalsIgnoreCase(baseUri.getScheme())) {
            throw new IllegalArgumentException(
                    "Unsupported API protocol."
            );
        }

        if (baseUri.getHost() == null) {
            throw new IllegalArgumentException(
                    "Invalid API host."
            );
        }

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(AppConfig.CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .configure(
                        DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                        false
                );
    }

    public <T> CompletableFuture<T> get(
            String endpoint,
            String token,
            TypeReference<T> responseType
    ) {
        return send(
                endpoint,
                "GET",
                null,
                token,
                responseType
        );
    }

    public <T> CompletableFuture<T> post(
            String endpoint,
            Object body,
            String token,
            TypeReference<T> responseType
    ) {
        return send(
                endpoint,
                "POST",
                body,
                token,
                responseType
        );
    }

    private <T> CompletableFuture<T> send(
            String endpoint,
            String method,
            Object body,
            String token,
            TypeReference<T> responseType
    ) {

        final HttpRequest request;

        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(resolveEndpoint(endpoint))
                    .timeout(AppConfig.REQUEST_TIMEOUT)
                    .header("Accept", "application/json");

            if (token != null && !token.isBlank()) {
                builder.header(
                        "Authorization",
                        "Bearer " + token
                );
            }

            if ("POST".equals(method)) {

                String json = body == null
                        ? "{}"
                        : objectMapper.writeValueAsString(body);

                builder.header(
                        "Content-Type",
                        "application/json"
                );

                builder.POST(
                        HttpRequest.BodyPublishers.ofString(json)
                );

            } else {
                builder.GET();
            }

            request = builder.build();

        } catch (JsonProcessingException exception) {

            return CompletableFuture.failedFuture(
                    new ApiException(
                            0,
                            "SERIALIZATION_ERROR",
                            "Unable to prepare the request.",
                            exception
                    )
            );
        }

        return httpClient.sendAsync(
                request,
                HttpResponse.BodyHandlers.ofString()
        ).handle((response, throwable) -> {

            if (throwable != null) {

                Throwable cause =
                        throwable instanceof CompletionException
                                && throwable.getCause() != null
                                ? throwable.getCause()
                                : throwable;

                throw new ApiException(
                        0,
                        "NETWORK_ERROR",
                        "Unable to communicate with the server.",
                        cause
                );
            }

            return decodeResponse(response, responseType);
        });
    }

    private <T> T decodeResponse(
            HttpResponse<String> response,
            TypeReference<T> responseType
    ) {

        int status = response.statusCode();

        if (status < 200 || status >= 300) {

            ApiResponse<Object> error;

            try {
                error = objectMapper.readValue(
                        response.body(),
                        new TypeReference<ApiResponse<Object>>() {}
                );

            } catch (JsonProcessingException exception) {

                throw new ApiException(
                        status,
                        "HTTP_ERROR",
                        "The server returned an unexpected response.",
                        exception
                );
            }

            throw new ApiException(
                    status,
                    error.code() == null
                            ? "HTTP_ERROR"
                            : error.code(),
                    error.message() == null
                            ? "The request failed."
                            : error.message(),
                    error.errors()
            );
        }

        try {
            T result = objectMapper.readValue(
                    response.body(),
                    responseType
            );

            if (result instanceof ApiResponse<?> envelope
                    && !envelope.success()) {

                throw new ApiException(
                        status,
                        envelope.code(),
                        envelope.message(),
                        envelope.errors()
                );
            }

            return result;

        } catch (JsonProcessingException exception) {

            throw new ApiException(
                    status,
                    "INVALID_RESPONSE",
                    "Unable to decode the server response.",
                    exception
            );
        }
    }

    private URI resolveEndpoint(String endpoint) {

        Objects.requireNonNull(endpoint);

        String relative = endpoint.startsWith("/")
                ? endpoint.substring(1)
                : endpoint;

        URI resolved = baseUri.resolve(relative).normalize();

        if (!Objects.equals(
                    baseUri.getScheme(),
                    resolved.getScheme()
                )
                || !Objects.equals(
                    baseUri.getAuthority(),
                    resolved.getAuthority()
                )
                || !resolved.getPath().startsWith(
                    baseUri.getPath()
                )) {

            throw new IllegalArgumentException(
                    "Endpoint must remain inside the configured API."
            );
        }

        return resolved;
    }
}
