package com.bracco.ledgerflow.portfolio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Mark-to-market calculation. Cost basis is positive for both long and short lots. */
public record PositionValuation(BigDecimal marketValue, BigDecimal unrealizedPnl) {

    public static PositionValuation calculate(BigDecimal quantity, BigDecimal costBasis, BigDecimal price) {
        Objects.requireNonNull(quantity);
        Objects.requireNonNull(costBasis);
        if (costBasis.signum() < 0 || price == null || price.signum() <= 0) {
            throw new IllegalArgumentException("A nonnegative cost basis and positive price are required");
        }
        BigDecimal marketValue = quantity.multiply(price).setScale(8, RoundingMode.HALF_UP);
        BigDecimal pnl = quantity.signum() < 0
                ? costBasis.add(marketValue) : marketValue.subtract(costBasis);
        return new PositionValuation(marketValue, pnl.setScale(8, RoundingMode.HALF_UP));
    }
}
