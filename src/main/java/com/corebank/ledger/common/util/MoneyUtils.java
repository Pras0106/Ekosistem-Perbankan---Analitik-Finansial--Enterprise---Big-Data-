package com.corebank.ledger.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Utility class for financial arithmetic enforcing fixed scale (4) and HALF_EVEN rounding.
 */
public final class MoneyUtils {

    public static final int SCALE = 4;
    public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_EVEN;

    private MoneyUtils() {
    }

    public static BigDecimal normalize(BigDecimal amount) {
        if (amount == null) {
            throw new IllegalArgumentException("Amount must not be null");
        }
        return amount.setScale(SCALE, ROUNDING_MODE);
    }

    public static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(SCALE, ROUNDING_MODE);
    }

    public static boolean isPositive(BigDecimal amount) {
        return amount != null && amount.compareTo(BigDecimal.ZERO) > 0;
    }
}
