package dev.guayand0.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;

public class EconomyAmountFormatter {

    private static final String[] SHORT_SUFFIXES = {"", "K", "M", "B", "T", "Q"};

    private final DecimalFormat amountFormat = new DecimalFormat("0.##");
    private final DecimalFormat shortAmountFormat = new DecimalFormat("0.#");
    private final DecimalFormat vaultAmountFormat = new DecimalFormat("0.00");

    public EconomyAmountFormatter() {
        shortAmountFormat.setRoundingMode(RoundingMode.DOWN);
    }

    public String format(BigDecimal amount) {
        return amountFormat.format(amount);
    }

    public String formatShort(BigDecimal amount) {
        BigDecimal normalizedAmount = amount.max(BigDecimal.ZERO);
        if (normalizedAmount.compareTo(BigDecimal.valueOf(1000)) < 0) {
            return shortAmountFormat.format(normalizedAmount);
        }

        int suffixIndex = 0;
        BigDecimal shortenedAmount = normalizedAmount;
        while (shortenedAmount.compareTo(BigDecimal.valueOf(1000)) >= 0 && suffixIndex < SHORT_SUFFIXES.length - 1) {
            shortenedAmount = shortenedAmount.movePointLeft(3);
            suffixIndex++;
        }

        return shortAmountFormat.format(shortenedAmount) + SHORT_SUFFIXES[suffixIndex];
    }

    public String formatVault(double amount) {
        return vaultAmountFormat.format(amount);
    }
}
