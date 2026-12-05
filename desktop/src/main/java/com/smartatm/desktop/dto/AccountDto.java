/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 *
 * @author styve-ndabo
 */
public record AccountDto(
        long id,

        @JsonProperty("masked_number")
        String maskedNumber,

        @JsonProperty("account_type")
        String accountType,

        String currency,

        BigDecimal balance,

        @JsonProperty("formatted_balance")
        String formattedBalance,

        String status,

        @JsonProperty("is_default")
        boolean defaultAccount
) {
}
