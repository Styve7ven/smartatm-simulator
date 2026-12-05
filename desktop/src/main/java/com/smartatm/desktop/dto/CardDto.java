/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 *
 * @author styve-ndabo
 */
public record CardDto(
        @JsonProperty("masked_number")
        String maskedNumber,

        @JsonProperty("cardholder_name")
        String cardholderName,

        @JsonProperty("expires_at")
        String expiresAt,

        String status
) {
}
