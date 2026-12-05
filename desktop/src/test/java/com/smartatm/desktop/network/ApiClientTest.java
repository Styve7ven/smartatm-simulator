package com.smartatm.desktop.network;

/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */

import com.fasterxml.jackson.core.type.TypeReference;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.exception.ApiException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class ApiClientTest {

    private HttpServer server;
    private ApiClient client;

    @BeforeEach
    void setUp() throws Exception {

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.start();

        client = new ApiClient(
                "http://127.0.0.1:"
                        + server.getAddress().getPort()
                        + "/api/v1/"
        );
    }

    @AfterEach
    void tearDown() {

        if (server != null) {
            server.stop(0);
        }
    }

    private void mockResponse(
            String endpoint,
            int status,
            String body
    ) {
        server.createContext(
                "/api/v1/" + endpoint,
                exchange -> {

                    byte[] bytes = body.getBytes(
                            StandardCharsets.UTF_8
                    );

                    exchange.getResponseHeaders().set(
                            "Content-Type",
                            "application/json"
                    );

                    exchange.sendResponseHeaders(
                            status,
                            bytes.length
                    );

                    try (var output =
                                 exchange.getResponseBody()) {

                        output.write(bytes);
                    }
                }
        );
    }

    @Test
    void successfulGetRequestIsDecoded() {

        mockResponse(
                "test",
                200,
                """
                {
                    "success": true,
                    "code": "SUCCESS",
                    "message": "OK",
                    "data": "SmartATM"
                }
                """
        );

        ApiResponse<String> response = client.get(
                "test",
                null,
                new TypeReference<ApiResponse<String>>() {}
        ).join();

        assertTrue(response.success());

        assertEquals("SmartATM", response.data());
    }

    @Test
    void unauthorizedResponseBecomesApiException() {

        mockResponse(
                "test",
                401,
                """
                {
                    "success": false,
                    "code": "INVALID_CREDENTIALS",
                    "message": "Invalid card number or PIN.",
                    "errors": null
                }
                """
        );

        CompletionException exception = assertThrows(
                CompletionException.class,
                () -> client.get(
                        "test",
                        null,
                        new TypeReference<ApiResponse<Object>>() {}
                ).join()
        );

        ApiException cause = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals(401, cause.getStatusCode());

        assertEquals(
                "INVALID_CREDENTIALS",
                cause.getCode()
        );
    }

    @Test
    void bearerTokenIsSent() {

        server.createContext(
                "/api/v1/protected",
                exchange -> {

                    String token = exchange
                            .getRequestHeaders()
                            .getFirst("Authorization");

                    boolean valid =
                            "Bearer demo-token".equals(token);

                    byte[] body = """
                            {"success":true,"data":"OK"}
                            """.getBytes(StandardCharsets.UTF_8);

                    exchange.sendResponseHeaders(
                            valid ? 200 : 401,
                            body.length
                    );

                    try (var output =
                                 exchange.getResponseBody()) {
                        output.write(body);
                    }
                }
        );

        ApiResponse<String> response = client.get(
                "protected",
                "demo-token",
                new TypeReference<ApiResponse<String>>() {}
        ).join();

        assertTrue(response.success());
    }

    @Test
    void postRequestIsSupported() {

        mockResponse(
                "login",
                200,
                """
                {
                    "success": true,
                    "code": "AUTHENTICATION_SUCCESS",
                    "data": "OK"
                }
                """
        );

        ApiResponse<String> response = client.post(
                "login",
                Map.of("pin", "1234"),
                null,
                new TypeReference<ApiResponse<String>>() {}
        ).join();

        assertEquals(
                "AUTHENTICATION_SUCCESS",
                response.code()
        );
    }

    @Test
    void malformedJsonIsRejected() {

        mockResponse("test", 200, "invalid-json");

        CompletionException exception = assertThrows(
                CompletionException.class,
                () -> client.get(
                        "test",
                        null,
                        new TypeReference<ApiResponse<Object>>() {}
                ).join()
        );

        ApiException cause = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertEquals("INVALID_RESPONSE", cause.getCode());
    }

    @Test
    void externalEndpointIsRejected() {

        assertThrows(
                IllegalArgumentException.class,
                () -> client.get(
                        "https://example.com/api",
                        "demo-token",
                        new TypeReference<ApiResponse<Object>>() {}
                )
        );
    }
}
