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
public record LogoutResponse(
        @JsonProperty("session_uuid")
        String sessionUuid
) {
}
