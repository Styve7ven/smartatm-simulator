/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.UUID;

/**
 *
 * @author styve-ndabo
 */
public record WithdrawalRequest(

        @JsonProperty("account_id")
        long accountId,

        @JsonProperty("amount")
        String amount,

        @JsonProperty("idempotency_key")
        String idempotencyKey

) {

    public static WithdrawalRequest create(
            long accountId,
            BigDecimal amount
    ) {
        return new WithdrawalRequest(
                accountId,
                Objects.requireNonNull(amount)
                        .setScale(2, RoundingMode.UNNECESSARY)
                        .toPlainString(),
                UUID.randomUUID().toString()
        );
    }
}
