/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.util;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Objects;

/**
 *
 * @author styve-ndabo
 */
public final class MoneyFormatter {

    private MoneyFormatter() {
    }

    public static String format(
            BigDecimal amount,
            String currency,
            boolean french
    ) {

        Objects.requireNonNull(amount);
        Objects.requireNonNull(currency);

        Locale locale = french
                ? Locale.FRANCE
                : Locale.US;

        NumberFormat formatter =
                NumberFormat.getNumberInstance(locale);

        formatter.setGroupingUsed(true);

        formatter.setMinimumFractionDigits(2);
        formatter.setMaximumFractionDigits(2);

        String symbol = switch (
                currency.toUpperCase(Locale.ROOT)
        ) {
            case "USD" -> "$";
            case "CDF" -> "FC";
            default -> currency;
        };

        String formatted = formatter.format(amount);

        if (!french && "USD".equalsIgnoreCase(currency)) {
            return symbol + formatted;
        }

        return formatted + "\u00A0" + symbol;
    }
}
