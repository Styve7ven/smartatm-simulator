/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.integration;

import com.fasterxml.jackson.core.type.TypeReference;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.dto.ApiResponse;
import com.smartatm.desktop.dto.SessionResponse;
import com.smartatm.desktop.exception.ApiException;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.service.AccountService;
import com.smartatm.desktop.service.AtmService;
import com.smartatm.desktop.service.AuthenticationService;
import com.smartatm.desktop.service.HealthService;
import com.smartatm.desktop.session.BankingSession;
import com.smartatm.desktop.session.SessionManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.math.BigDecimal;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 *
 * @author styve-ndabo
 */
@EnabledIfSystemProperty(
        named = "smartatm.integration",
        matches = "true"
)
class BankingIntegrationTest {

    private static final String DEMO_CARD =
            "9999000000000001";

    private static final String DEMO_PIN = "1234";

    private ApiClient apiClient;
    private SessionManager sessionManager;

    private AuthenticationService authenticationService;
    private AccountService accountService;
    private AtmService atmService;

    @BeforeEach
    void setUp() {

        apiClient = new ApiClient(
                AppConfig.API_BASE_URL
        );

        sessionManager = new SessionManager();

        authenticationService =
                new AuthenticationService(
                        apiClient,
                        sessionManager
                );

        accountService = new AccountService(
                apiClient,
                sessionManager
        );

        atmService = new AtmService(apiClient);
    }

    @AfterEach
    void tearDown() {

        try {

            if (sessionManager.current().isPresent()) {
                await(authenticationService.logout());
            }

        } finally {
            sessionManager.clear();
        }
    }

    private static <T> T await(
            CompletableFuture<T> future
    ) {

        return future
                .orTimeout(20, TimeUnit.SECONDS)
                .join();
    }

    private BankingSession login() {

        return await(
                authenticationService.login(
                        DEMO_CARD,
                        DEMO_PIN
                )
        );
    }

    @Test
    void backendIsOnline() {

        var response = await(
                new HealthService().checkHealth()
        );

        assertNotNull(response);
        assertTrue(response.isOnline());
    }

    @Test
    void primaryAtmIsOperational() {

        var terminal = await(
                atmService.getStatus("ATM-001")
        );

        assertEquals("ACTIVE", terminal.status());
        assertTrue(terminal.operational());
    }

    @Test
    void maintenanceAtmIsNotOperational() {

        var terminal = await(
                atmService.getStatus("ATM-003")
        );

        assertEquals(
                "MAINTENANCE",
                terminal.status()
        );

        assertFalse(terminal.operational());
    }

    @Test
    void outOfServiceAtmIsNotOperational() {

        var terminal = await(
                atmService.getStatus("ATM-004")
        );

        assertEquals(
                "OUT_OF_SERVICE",
                terminal.status()
        );

        assertFalse(terminal.operational());
    }

    @Test
    void realAuthenticationOpensSession() {

        BankingSession session = login();

        assertNotNull(session);
        assertFalse(session.token().isBlank());

        assertTrue(
                sessionManager.isAuthenticated()
        );

        assertEquals(
                "ACTIVE",
                session.session().status()
        );

        assertEquals(
                "CUS-000001",
                session.customer().customerNumber()
        );

        assertEquals(
                "**** **** **** 0001",
                session.card().maskedNumber()
        );

        assertTrue(
                sessionManager.remainingSeconds() > 0
        );

        assertTrue(
                sessionManager.idleRemainingSeconds() > 0
        );
    }

    @Test
    void authenticatedProfileCanBeRetrieved() {

        BankingSession original = login();

        BankingSession refreshed = await(
                authenticationService.me()
        );

        assertEquals(
                original.session().uuid(),
                refreshed.session().uuid()
        );

        assertEquals(
                original.customer(),
                refreshed.customer()
        );

        assertEquals(
                original.token(),
                refreshed.token()
        );

        assertTrue(
                sessionManager.isAuthenticated()
        );
    }

    @Test
    void customerAccountsCanBeRetrieved() {

        login();

        var accounts = await(
                accountService.getAccounts()
        );

        assertEquals(2, accounts.size());

        var usd = accounts.stream()
                .filter(account ->
                        "USD".equals(account.currency())
                )
                .findFirst()
                .orElseThrow();

        var cdf = accounts.stream()
                .filter(account ->
                        "CDF".equals(account.currency())
                )
                .findFirst()
                .orElseThrow();

        assertTrue(usd.defaultAccount());
        assertFalse(cdf.defaultAccount());

        assertNotNull(usd.balance());
        assertNotNull(cdf.balance());

        assertTrue(
                usd.balance().compareTo(
                        BigDecimal.ZERO
                ) >= 0
        );

        assertTrue(
                cdf.balance().compareTo(
                        BigDecimal.ZERO
                ) >= 0
        );
    }

    @Test
    void logoutClearsLocalSession() {

        login();

        await(authenticationService.logout());

        assertTrue(
                sessionManager.current().isEmpty()
        );

        assertFalse(
                sessionManager.isAuthenticated()
        );

        assertEquals(
                0,
                sessionManager.remainingSeconds()
        );
    }

    @Test
    void revokedTokenCannotBeReused() {

        BankingSession session = login();

        String revokedToken = session.token();

        await(authenticationService.logout());

        CompletionException exception =
                assertThrows(
                        CompletionException.class,
                        () -> await(
                                apiClient.get(
                                        "auth/me",
                                        revokedToken,
                                        new TypeReference<
                                                ApiResponse<SessionResponse>
                                        >() {}
                                )
                        )
                );

        ApiException apiError = assertInstanceOf(
                ApiException.class,
                exception.getCause()
        );

        assertTrue(apiError.isUnauthorized());

        assertEquals(
                "UNAUTHENTICATED",
                apiError.getCode()
        );
    }
}