package com.bracco.ledgerflow.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PositionValuationTest {
    @Test
    void calculatesLongAndShortWithoutChangingCostBasis() {
        var cost = new BigDecimal("100");
        var longPosition = PositionValuation.calculate(new BigDecimal("5"), cost, new BigDecimal("25"));
        var shortPosition = PositionValuation.calculate(new BigDecimal("-5"), cost, new BigDecimal("15"));
        assertThat(longPosition.marketValue()).isEqualByComparingTo("125");
        assertThat(longPosition.unrealizedPnl()).isEqualByComparingTo("25");
        assertThat(shortPosition.marketValue()).isEqualByComparingTo("-75");
        assertThat(shortPosition.unrealizedPnl()).isEqualByComparingTo("25");
        assertThat(cost).isEqualByComparingTo("100");
    }

    @Test
    void rejectsInvalidPrices() {
        assertThatThrownBy(() -> PositionValuation.calculate(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
