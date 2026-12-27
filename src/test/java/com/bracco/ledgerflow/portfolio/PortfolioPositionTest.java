package com.bracco.ledgerflow.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.investment.InsufficientPositionException;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.user.User;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PortfolioPositionTest {

    @Test
    void shouldMaintainWeightedAverageCostAndRealizedProfit() {
        User owner = new User("Position Owner", null);
        Portfolio portfolio = new Portfolio("Growth", "growth", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");

        position.apply(
                InvestmentTransactionSide.BUY,
                new BigDecimal("10.00000000"),
                new BigDecimal("202.50000000"),
                UUID.randomUUID(),
                Instant.parse("2026-12-26T12:00:00Z")
        );
        position.apply(
                InvestmentTransactionSide.SELL,
                new BigDecimal("4.00000000"),
                new BigDecimal("90.00000000"),
                UUID.randomUUID(),
                Instant.parse("2026-12-27T12:00:00Z")
        );

        assertEquals(new BigDecimal("6.00000000"), position.getQuantity());
        assertEquals(new BigDecimal("20.25000000"), position.getAverageCost());
        assertEquals(new BigDecimal("121.50000000"), position.getCostBasis());
        assertEquals(new BigDecimal("9.00000000"), position.getRealizedPnl());
    }

    @Test
    void shouldRejectSaleAboveCurrentPosition() {
        User owner = new User("Position Owner", null);
        Portfolio portfolio = new Portfolio("Growth", "growth", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");

        assertThrows(InsufficientPositionException.class, () ->
                position.apply(
                        InvestmentTransactionSide.SELL,
                        new BigDecimal("1.00000000"),
                        new BigDecimal("20.00000000"),
                        UUID.randomUUID(),
                        Instant.now()
                ));
    }
}
