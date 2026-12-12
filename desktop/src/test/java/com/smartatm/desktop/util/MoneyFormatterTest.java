/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.util;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 *
 * @author styve-ndabo
 */
class MoneyFormatterTest {

    private String normalize(String value) {

        return value
                .replace('\u202F', ' ')
                .replace('\u00A0', ' ');
    }

    @Test
    void formatsUsdInFrench() {

        assertEquals(
                "2 500,00 $",
                normalize(MoneyFormatter.format(
                        new BigDecimal("2500.00"),
                        "USD",
                        true
                ))
        );
    }

    @Test
    void formatsUsdInEnglish() {

        assertEquals(
                "$2,500.00",
                MoneyFormatter.format(
                        new BigDecimal("2500.00"),
                        "USD",
                        false
                )
        );
    }

    @Test
    void formatsCdfInFrench() {

        assertEquals(
                "5 000 000,00 FC",
                normalize(MoneyFormatter.format(
                        new BigDecimal("5000000.00"),
                        "CDF",
                        true
                ))
        );
    }

    @Test
    void formatsCdfInEnglish() {

        assertEquals(
                "5,000,000.00 FC",
                normalize(MoneyFormatter.format(
                        new BigDecimal("5000000.00"),
                        "CDF",
                        false
                ))
        );
    }

    @Test
    void formatsZeroBalance() {

        assertEquals(
                "$0.00",
                MoneyFormatter.format(
                        BigDecimal.ZERO,
                        "USD",
                        false
                )
        );
    }

    @Test
    void preservesLargeDecimalAmounts() {

        assertEquals(
                "$9,999,999,999,999,999.99",
                MoneyFormatter.format(
                        new BigDecimal(
                                "9999999999999999.99"
                        ),
                        "USD",
                        false
                )
        );
    }
}
