/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 *
 * @author styve-ndabo
 */
public record TransactionDto(

        String reference,

        String type,

        String status,

        @JsonProperty("account_id")
        long accountId,

        @JsonProperty("masked_account_number")
        String maskedAccountNumber,

        String currency,

        BigDecimal amount,

        BigDecimal fee,

        @JsonProperty("balance_before")
        BigDecimal balanceBefore,

        @JsonProperty("balance_after")
        BigDecimal balanceAfter,

        @JsonProperty("terminal_code")
        String terminalCode,

        @JsonProperty("created_at")
        OffsetDateTime createdAt

) {

    public boolean isCompleted() {
        return "COMPLETED".equals(status);
    }

    public boolean isWithdrawal() {
        return "WITHDRAWAL".equals(type);
    }

    public boolean isDeposit() {
        return "DEPOSIT".equals(type);
    }

    public BigDecimal totalDebit() {
        return amount.add(fee);
    }
}
