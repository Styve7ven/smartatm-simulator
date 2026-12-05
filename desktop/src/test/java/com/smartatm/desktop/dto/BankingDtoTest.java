/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class BankingDtoTest {

    private final ObjectMapper mapper =
            new ObjectMapper()
                    .registerModule(new JavaTimeModule());

    @Test
    void loginRequestUsesLaravelFieldNames() throws Exception {

        LoginRequest request = new LoginRequest(
                "9999000000000001",
                "1234",
                "ATM-001"
        );

        var json = mapper.readTree(
                mapper.writeValueAsString(request)
        );

        assertEquals(
                "9999000000000001",
                json.get("card_number").asText()
        );

        assertEquals("1234", json.get("pin").asText());

        assertEquals(
                "ATM-001",
                json.get("terminal_code").asText()
        );
    }

    @Test
    void loginRequestDoesNotExposeCredentialsInToString() {

        LoginRequest request = new LoginRequest(
                "9999000000000001",
                "1234",
                "ATM-001"
        );

        assertFalse(request.toString().contains("1234"));

        assertFalse(
                request.toString().contains("9999000000000001")
        );
    }

    @Test
    void accountBalanceUsesBigDecimal() throws Exception {

        String json = """
                {
                    "id": 1,
                    "masked_number": "****0001",
                    "account_type": "CURRENT",
                    "currency": "USD",
                    "balance": "2500.00",
                    "formatted_balance": "$2,500.00",
                    "status": "ACTIVE",
                    "is_default": true
                }
                """;

        AccountDto account = mapper.readValue(
                json,
                AccountDto.class
        );

        assertEquals(
                new BigDecimal("2500.00"),
                account.balance()
        );

        assertTrue(account.defaultAccount());

        assertEquals("USD", account.currency());
    }

    @Test
    void sessionDatesAreDeserialized() throws Exception {

        String json = """
                {
                    "uuid": "demo-session",
                    "status": "ACTIVE",
                    "started_at": "2026-12-05T10:00:00+00:00",
                    "expires_at": "2026-12-05T10:10:00+00:00",
                    "expires_in": 600,
                    "idle_timeout": 120,
                    "idle_expires_in": 120
                }
                """;

        SessionDto session = mapper.readValue(
                json,
                SessionDto.class
        );

        assertEquals(600, session.expiresIn());

        assertEquals(120, session.idleTimeout());

        assertEquals(
                10,
                session.expiresAt().getMinute()
        );
    }

    @Test
    void genericApiResponseIsDeserialized() throws Exception {

        String json = """
                {
                    "success": true,
                    "code": "SESSION_RETRIEVED",
                    "message": "Success",
                    "data": {
                        "customer_number": "CUS-000001",
                        "first_name": "Demo",
                        "last_name": "Customer",
                        "full_name": "Demo Customer"
                    }
                }
                """;

        ApiResponse<CustomerDto> response =
                mapper.readValue(
                        json,
                        new TypeReference<ApiResponse<CustomerDto>>() {}
                );

        assertTrue(response.success());

        assertEquals(
                "Demo Customer",
                response.data().fullName()
        );
    }

    @Test
    void loginResponseDoesNotExposeTokenInToString() {

        LoginResponse response = new LoginResponse(
                "sensitive-demo-token",
                "Bearer",
                null,
                null,
                null,
                null,
                java.util.List.of()
        );

        assertFalse(
                response.toString()
                        .contains("sensitive-demo-token")
        );
    }
}
