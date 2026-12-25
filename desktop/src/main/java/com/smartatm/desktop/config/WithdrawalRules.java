/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.config;

import java.math.BigDecimal;
import java.util.List;

/**
 *
 * @author styve-ndabo
 */
public record WithdrawalRules(
        BigDecimal minimum,
        BigDecimal maximum,
        BigDecimal multiple,
        BigDecimal fee,
        List<BigDecimal> presets
) {

    public WithdrawalRules {
        presets = List.copyOf(presets);
    }

    public static WithdrawalRules forCurrency(String currency) {

        return switch (currency) {

            case "USD" -> new WithdrawalRules(
                    new BigDecimal("10.00"),
                    new BigDecimal("1000.00"),
                    new BigDecimal("10.00"),
                    BigDecimal.ZERO,
                    amounts(20, 50, 100, 200, 300, 500)
            );

            case "CDF" -> new WithdrawalRules(
                    new BigDecimal("5000.00"),
                    new BigDecimal("1000000.00"),
                    new BigDecimal("5000.00"),
                    BigDecimal.ZERO,
                    amounts(
                            10000,
                            20000,
                            50000,
                            100000,
                            200000,
                            500000
                    )
            );

            default -> throw new IllegalArgumentException(
                    "Unsupported currency: " + currency
            );
        };
    }

    public boolean isValidAmount(BigDecimal amount) {

        return amount != null
                && amount.stripTrailingZeros().scale() <= 2
                && amount.compareTo(minimum) >= 0
                && amount.compareTo(maximum) <= 0
                && amount.remainder(multiple).signum() == 0;
    }

    public BigDecimal totalDebit(BigDecimal amount) {
        return amount.add(fee);
    }

    private static List<BigDecimal> amounts(long... values) {

        return java.util.Arrays.stream(values)
                .mapToObj(BigDecimal::valueOf)
                .toList();
    }
}
