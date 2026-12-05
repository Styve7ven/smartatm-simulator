/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

import java.util.List;
import java.util.Map;

/**
 *
 * @author styve-ndabo
 */
public record ApiResponse<T>(
        boolean success,
        String code,
        String message,
        T data,
        Map<String, List<String>> errors
) {
}
