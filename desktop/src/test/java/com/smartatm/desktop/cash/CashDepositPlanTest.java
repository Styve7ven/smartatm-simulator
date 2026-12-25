/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.cash;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class CashDepositPlanTest {

    @Test
    void emptyPlanIsNotValid() {
        CashDepositPlan plan = new CashDepositPlan("USD");
        assertEquals(BigDecimal.ZERO, plan.total());
        assertEquals(0, plan.noteCount());
        assertFalse(plan.isValid());
    }

    @Test
    void usdNotesAreCountedExactly() {
        CashDepositPlan plan = new CashDepositPlan("USD");
        assertEquals(List.of(10L, 20L, 50L, 100L), plan.denominations());
        assertTrue(plan.add(100));
        assertTrue(plan.add(50));
        assertTrue(plan.add(20));
        assertTrue(plan.add(20));
        assertEquals(BigDecimal.valueOf(190), plan.total());
        assertEquals(4, plan.noteCount());
        assertEquals(2, plan.count(20));
        assertTrue(plan.isValid());
    }

    @Test
    void cdfNotesAreCountedExactly() {
        CashDepositPlan plan = new CashDepositPlan("CDF");
        assertEquals(List.of(5000L, 10000L, 20000L), plan.denominations());
        assertTrue(plan.add(20000));
        assertTrue(plan.add(10000));
        assertTrue(plan.add(5000));
        assertEquals(BigDecimal.valueOf(35000), plan.total());
        assertEquals(3, plan.noteCount());
        assertTrue(plan.isValid());
    }

    @Test
    void unsupportedNotesAndCurrenciesAreRejected() {
        CashDepositPlan plan = new CashDepositPlan("USD");
        assertFalse(plan.add(5));
        assertFalse(plan.add(5000));
        assertFalse(plan.add(-10));
        assertEquals(0, plan.noteCount());
        assertThrows(IllegalArgumentException.class, () -> new CashDepositPlan("EUR"));
    }

    @Test
    void usdMaximumCannotBeExceeded() {
        CashDepositPlan plan = new CashDepositPlan("USD");
        for (int i = 0; i < 10; i++) {
            assertTrue(plan.add(100));
        }
        assertTrue(plan.isValid());
        assertFalse(plan.add(10));
        assertEquals(BigDecimal.valueOf(1000), plan.total());
        assertEquals(10, plan.noteCount());
    }

    @Test
    void cdfMaximumCannotBeExceeded() {
        CashDepositPlan plan = new CashDepositPlan("CDF");
        for (int i = 0; i < 50; i++) {
            assertTrue(plan.add(20000));
        }
        assertTrue(plan.isValid());
        assertFalse(plan.add(5000));
        assertEquals(BigDecimal.valueOf(1000000), plan.total());
        assertEquals(50, plan.noteCount());
    }

    @Test
    void removingNotesNeverMakesCountNegative() {
        CashDepositPlan plan = new CashDepositPlan("USD");
        assertTrue(plan.add(20));
        assertTrue(plan.add(20));
        assertTrue(plan.remove(20));
        assertEquals(BigDecimal.valueOf(20), plan.total());
        assertTrue(plan.remove(20));
        assertFalse(plan.remove(20));
        assertEquals(0, plan.count(20));
        assertFalse(plan.isValid());
    }

    @Test
    void clearingOrChangingCurrencyDoesNotCarryNotesOver() {
        CashDepositPlan usd = new CashDepositPlan("USD");
        assertTrue(usd.add(100));
        CashDepositPlan cdf = new CashDepositPlan("CDF");
        assertEquals(0, cdf.noteCount());
        assertFalse(cdf.isValid());
        usd.clear();
        assertEquals(0, usd.noteCount());
        assertEquals(BigDecimal.ZERO, usd.total());
    }
}