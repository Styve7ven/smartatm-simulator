/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.OffsetDateTime;

/**
 *
 * @author styve-ndabo
 */
public record SessionDto(
        String uuid,
        String status,

        @JsonProperty("started_at")
        OffsetDateTime startedAt,

        @JsonProperty("expires_at")
        OffsetDateTime expiresAt,

        @JsonProperty("expires_in")
        long expiresIn,

        @JsonProperty("idle_timeout")
        long idleTimeout,

        @JsonProperty("idle_expires_in")
        long idleExpiresIn
) {
}
