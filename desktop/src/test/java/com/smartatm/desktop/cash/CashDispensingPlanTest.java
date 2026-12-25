/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.cash;

import com.smartatm.desktop.cash.CashDispensingPlan.BanknoteBundle;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class CashDispensingPlanTest {

    @Test
    void usdUsesLargestDenominationsFirst() {

        CashDispensingPlan plan = CashDispensingPlan.create(
                "USD", new BigDecimal("180.00")
        );

        assertEquals("USD", plan.currency());
        assertEquals(new BigDecimal("180.00"), plan.amount());

        assertEquals(
                List.of(
                        new BanknoteBundle(100, 1),
                        new BanknoteBundle(50, 1),
                        new BanknoteBundle(20, 1),
                        new BanknoteBundle(10, 1)
                ),
                plan.bundles()
        );

        assertEquals(4, plan.totalNotes());
    }

    @Test
    void cdfUsesLargestDenominationsFirst() {

        CashDispensingPlan plan = CashDispensingPlan.create(
                "CDF", new BigDecimal("35000.00")
        );

        assertEquals("CDF", plan.currency());

        assertEquals(
                List.of(
                        new BanknoteBundle(20_000, 1),
                        new BanknoteBundle(10_000, 1),
                        new BanknoteBundle(5_000, 1)
                ),
                plan.bundles()
        );

        assertEquals(3, plan.totalNotes());
    }

    @Test
    void usdMinimumAndMaximumAreDispensable() {

        var minimum = CashDispensingPlan.create(
                "USD", BigDecimal.TEN
        );

        var maximum = CashDispensingPlan.create(
                "USD", BigDecimal.valueOf(1000)
        );

        assertEquals(
                List.of(new BanknoteBundle(10, 1)),
                minimum.bundles()
        );

        assertEquals(
                List.of(new BanknoteBundle(100, 10)),
                maximum.bundles()
        );
    }

    @Test
    void cdfMinimumAndMaximumAreDispensable() {

        var minimum = CashDispensingPlan.create(
                "CDF", BigDecimal.valueOf(5_000)
        );

        var maximum = CashDispensingPlan.create(
                "CDF", BigDecimal.valueOf(1_000_000)
        );

        assertEquals(
                List.of(new BanknoteBundle(5_000, 1)),
                minimum.bundles()
        );

        assertEquals(
                List.of(new BanknoteBundle(20_000, 50)),
                maximum.bundles()
        );
    }

    @Test
    void allOneHundredValidUsdAmountsProduceExactCash() {

        for (int amount = 10; amount <= 1000; amount += 10) {

            verifyPlan(
                    "USD",
                    amount,
                    Set.of(100, 50, 20, 10)
            );
        }
    }

    @Test
    void allTwoHundredValidCdfAmountsProduceExactCash() {

        for (int amount = 5_000;
                amount <= 1_000_000;
                amount += 5_000) {

            verifyPlan(
                    "CDF",
                    amount,
                    Set.of(20_000, 10_000, 5_000)
            );
        }
    }

    @Test
    void invalidAmountsAreRejected() {

        for (String amount : List.of(
                "0", "-10", "5", "25", "10.50",
                "1010", "99999999999999999999"
        )) {

            assertThrows(
                    IllegalArgumentException.class,
                    () -> CashDispensingPlan.create(
                            "USD", new BigDecimal(amount)
                    )
            );
        }

        for (String amount : List.of(
                "4999", "12500", "1005000"
        )) {

            assertThrows(
                    IllegalArgumentException.class,
                    () -> CashDispensingPlan.create(
                            "CDF", new BigDecimal(amount)
                    )
            );
        }

        assertThrows(
                IllegalArgumentException.class,
                () -> CashDispensingPlan.create("USD", null)
        );
    }

    @Test
    void unsupportedCurrencyIsRejected() {

        assertThrows(
                IllegalArgumentException.class,
                () -> CashDispensingPlan.create(
                        "EUR", BigDecimal.TEN
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> CashDispensingPlan.create(
                        null, BigDecimal.TEN
                )
        );
    }

    @Test
    void bundlesAreImmutable() {

        var plan = CashDispensingPlan.create(
                "USD", new BigDecimal("70")
        );

        assertThrows(
                UnsupportedOperationException.class,
                () -> plan.bundles().clear()
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new BanknoteBundle(0, 1)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new BanknoteBundle(10, 0)
        );
    }

    private static void verifyPlan(
            String currency,
            int amount,
            Set<Integer> allowedDenominations
    ) {

        var plan = CashDispensingPlan.create(
                currency, BigDecimal.valueOf(amount)
        );

        var total = plan.bundles().stream()
                .map(BanknoteBundle::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertEquals(
                0,
                total.compareTo(BigDecimal.valueOf(amount))
        );

        assertTrue(plan.totalNotes() > 0);

        assertTrue(plan.bundles().stream().allMatch(
                bundle -> allowedDenominations.contains(
                        bundle.denomination()
                ) && bundle.quantity() > 0
        ));

        assertEquals(
                plan.bundles().stream()
                        .mapToInt(BanknoteBundle::quantity)
                        .sum(),
                plan.totalNotes()
        );
    }
}
