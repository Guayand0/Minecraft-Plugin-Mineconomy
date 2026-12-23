package dev.guayand0.economy;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {
    // At 2^46 the spacing between successive larger Vault doubles exceeds one cent.
    public static final BigDecimal MAX = BigDecimal.valueOf(1L << 46);
    public static final int SCALE = 2;

    private Money() {}

    public static BigDecimal fromVault(double amount) {
        if (!Double.isFinite(amount) || amount < 0 || amount > MAX.doubleValue()) return null;
        // Accept only amounts that round-trip to the same double at cent precision.
        BigDecimal cents = BigDecimal.valueOf(amount).setScale(SCALE, RoundingMode.HALF_UP);
        return cents.doubleValue() == amount ? cents : null;
    }

    public static boolean isValid(BigDecimal value) {
        return value.signum() >= 0 && value.compareTo(MAX) <= 0
                && value.stripTrailingZeros().scale() <= SCALE;
    }

    public static BigDecimal requireValid(BigDecimal value) {
        if (!isValid(value)) throw new IllegalArgumentException("Invalid monetary amount: " + value);
        return value.stripTrailingZeros();
    }

    public static BigDecimal fromStorage(BigDecimal value) {
        BigDecimal bounded = value.max(BigDecimal.ZERO).min(MAX);
        if (bounded.scale() > SCALE) bounded = bounded.setScale(SCALE, RoundingMode.DOWN);
        return bounded.stripTrailingZeros();
    }
}
