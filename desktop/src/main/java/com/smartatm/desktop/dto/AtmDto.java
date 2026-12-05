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
public record AtmDto(
        String code,
        String name,
        String location,
        String status,
        boolean operational,

        @JsonProperty("supported_currencies")
        List<String> supportedCurrencies
) {
}
