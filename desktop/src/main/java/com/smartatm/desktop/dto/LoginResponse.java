/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 *
 * @author styve-ndabo
 */
public record LoginResponse(
        String token,

        @JsonProperty("token_type")
        String tokenType,

        SessionDto session,
        CustomerDto customer,
        CardDto card,
        AtmDto terminal,
        List<AccountDto> accounts
) {
    @Override
    public String toString() {
        return "LoginResponse[token=REDACTED]";
    }
}

