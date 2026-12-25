/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.cash;

import com.smartatm.desktop.config.DepositRules;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 *
 * @author styve-ndabo
 *
 * Virtual notes belonging to one currency and one unsubmitted deposit.
 */
public final class CashDepositPlan {

    private final String currency;
    private final DepositRules rules;
    private final List<Long> denominations;
    private final Map<Long, Integer> quantities = new LinkedHashMap<>();

    public CashDepositPlan(String currency) {
        this.currency = currency;
        this.rules = DepositRules.forCurrency(currency);
        this.denominations = switch (currency) {
            case "USD" -> List.of(10L, 20L, 50L, 100L);
            case "CDF" -> List.of(5000L, 10000L, 20000L);
            default -> throw new IllegalArgumentException("Unsupported currency.");
        };
    }

    public String currency() {
        return currency;
    }

    public DepositRules rules() {
        return rules;
    }

    public List<Long> denominations() {
        return denominations;
    }

    public int count(long denomination) {
        return quantities.getOrDefault(denomination, 0);
    }

    public int noteCount() {
        return quantities.values().stream().mapToInt(Integer::intValue).sum();
    }

    public BigDecimal total() {
        return quantities.entrySet().stream()
                .map(entry -> BigDecimal.valueOf(entry.getKey())
                        .multiply(BigDecimal.valueOf(entry.getValue())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public boolean canAdd(long denomination) {
        return denominations.contains(denomination)
                && total().add(BigDecimal.valueOf(denomination))
                        .compareTo(rules.maximum()) <= 0;
    }

    public boolean add(long denomination) {
        if (!canAdd(denomination)) {
            return false;
        }
        quantities.merge(denomination, 1, Integer::sum);
        return true;
    }

    public boolean remove(long denomination) {
        int current = count(denomination);
        if (current == 0) {
            return false;
        }
        if (current == 1) {
            quantities.remove(denomination);
        } else {
            quantities.put(denomination, current - 1);
        }
        return true;
    }

    public boolean isValid() {
        return rules.isValidAmount(total());
    }

    public void clear() {
        quantities.clear();
    }
}
