/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import java.util.List;

/**
 *
 * @author styve-ndabo
 */
public record SessionResponse(
        SessionDto session,
        CustomerDto customer,
        CardDto card,
        AtmDto terminal,
        List<AccountDto> accounts
) {
}
