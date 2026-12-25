/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.cash;

import com.smartatm.desktop.config.WithdrawalRules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 *
 * @author styve-ndabo
 */
public final class CashDispensingPlan {

    private static final List<Integer> USD_NOTES =
            List.of(100, 50, 20, 10);

    private static final List<Integer> CDF_NOTES =
            List.of(20_000, 10_000, 5_000);

    public record BanknoteBundle(int denomination, int quantity) {

        public BanknoteBundle {
            if (denomination <= 0 || quantity <= 0) {
                throw new IllegalArgumentException(
                        "Invalid banknote bundle."
                );
            }
        }

        public BigDecimal total() {
            return BigDecimal.valueOf(denomination)
                    .multiply(BigDecimal.valueOf(quantity));
        }
    }

    private final String currency;
    private final BigDecimal amount;
    private final List<BanknoteBundle> bundles;
    private final int totalNotes;

    private CashDispensingPlan(
            String currency,
            BigDecimal amount,
            List<BanknoteBundle> bundles
    ) {
        this.currency = currency;
        this.amount = amount.setScale(2);
        this.bundles = List.copyOf(bundles);
        this.totalNotes = bundles.stream()
                .mapToInt(BanknoteBundle::quantity)
                .sum();
    }

    public static CashDispensingPlan create(
            String currency,
            BigDecimal amount
    ) {
        if (currency == null) {
            throw new IllegalArgumentException("Currency is required.");
        }

        List<Integer> denominations = switch (currency) {
            case "USD" -> USD_NOTES;
            case "CDF" -> CDF_NOTES;
            default -> throw new IllegalArgumentException(
                    "Unsupported currency: " + currency
            );
        };

        if (!WithdrawalRules.forCurrency(currency)
                .isValidAmount(amount)) {

            throw new IllegalArgumentException(
                    "Amount cannot be dispensed."
            );
        }

        int remaining = amount.intValueExact();

        List<BanknoteBundle> bundles = new ArrayList<>();

        for (int denomination : denominations) {

            int quantity = remaining / denomination;

            if (quantity > 0) {
                bundles.add(new BanknoteBundle(
                        denomination,
                        quantity
                ));
                remaining %= denomination;
            }
        }

        if (remaining != 0 || bundles.isEmpty()) {
            throw new IllegalStateException(
                    "Unable to build exact cash dispensing plan."
            );
        }

        return new CashDispensingPlan(
                currency,
                amount,
                bundles
        );
    }

    public String currency() {
        return currency;
    }

    public BigDecimal amount() {
        return amount;
    }

    public List<BanknoteBundle> bundles() {
        return bundles;
    }

    public int totalNotes() {
        return totalNotes;
    }
}
