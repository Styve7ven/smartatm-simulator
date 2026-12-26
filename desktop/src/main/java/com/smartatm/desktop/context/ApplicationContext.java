/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.context;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.updates.UpdateChecker;
import com.smartatm.desktop.i18n.LanguageManager;
import com.smartatm.desktop.model.DemoCard;
import com.smartatm.desktop.network.ApiClient;
import com.smartatm.desktop.service.AccountService;
import com.smartatm.desktop.service.AtmService;
import com.smartatm.desktop.service.AuthenticationService;
import com.smartatm.desktop.session.SessionManager;
import com.smartatm.desktop.session.SessionLifecycleManager;
import com.smartatm.desktop.lifecycle.ApplicationShutdownManager;
import com.smartatm.desktop.service.WithdrawalService;
import com.smartatm.desktop.session.SessionMonitor;
import com.smartatm.desktop.service.TransactionHistoryService;
import com.smartatm.desktop.service.DepositService;

import java.util.Objects;
import java.util.Optional;

/**
 *
 * @author styve-ndabo
 */
public final class ApplicationContext {

    private final ApiClient apiClient;

    private final SessionManager sessionManager;

    private final SessionLifecycleManager sessionLifecycleManager;

    private final AuthenticationService authenticationService;

    private final SessionMonitor sessionMonitor;

    private final ApplicationShutdownManager applicationShutdownManager;

    private final AccountService accountService;

    private final WithdrawalService withdrawalService;
    
    private final DepositService depositService;

    private final TransactionHistoryService transactionHistoryService;

    private final AtmService atmService;

    private final LanguageManager languageManager;

    private final UpdateChecker updateChecker = UpdateChecker.forApplication();

    private DemoCard selectedCard;

    public ApplicationContext() {

        apiClient = new ApiClient(
                AppConfig.API_BASE_URL
        );

        sessionManager = new SessionManager();

        sessionMonitor = new SessionMonitor(sessionManager);

        languageManager = new LanguageManager();

        authenticationService =
                new AuthenticationService(
                        apiClient,
                        sessionManager
        );

        sessionLifecycleManager =
                new SessionLifecycleManager(
                        authenticationService,
                        this::ejectCard
        );

        applicationShutdownManager =
                new ApplicationShutdownManager(
                        authenticationService,
                        sessionLifecycleManager
        );

        accountService = new AccountService(
                apiClient,
                sessionManager
        );

        this.withdrawalService = new WithdrawalService(
            apiClient,
            sessionManager
        );
        
        this.depositService = new DepositService(
                apiClient,
                sessionManager
        );

        this.transactionHistoryService =
            new TransactionHistoryService(
                    apiClient,
                    sessionManager
        );

        atmService = new AtmService(apiClient);
    }

    public UpdateChecker getUpdateChecker() {
        return updateChecker;
    }

    public ApiClient getApiClient() {
        return apiClient;
    }

    public SessionManager getSessionManager() {
        return sessionManager;
    }

    public SessionMonitor getSessionMonitor() {
    return sessionMonitor;
    }

    public SessionLifecycleManager getSessionLifecycleManager() {
        return sessionLifecycleManager;
    }

    public ApplicationShutdownManager getApplicationShutdownManager() {
        return applicationShutdownManager;
    }

    public AuthenticationService getAuthenticationService() {
        return authenticationService;
    }

    public AccountService getAccountService() {
        return accountService;
    }

    public AtmService getAtmService() {
        return atmService;
    }

    public LanguageManager getLanguageManager() {
        return languageManager;
    }

    public void selectCard(DemoCard card) {

        selectedCard = Objects.requireNonNull(card);
    }

    public Optional<DemoCard> getSelectedCard() {

        return Optional.ofNullable(selectedCard);
    }

    public void ejectCard() {
        selectedCard = null;
    }

    public WithdrawalService getWithdrawalService() {
        return withdrawalService;
    }
    
    public DepositService getDepositService() {
        return depositService;
    }

    public TransactionHistoryService getTransactionHistoryService() {
        return transactionHistoryService;
    }
}
