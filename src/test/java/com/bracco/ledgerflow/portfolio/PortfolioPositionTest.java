package com.bracco.ledgerflow.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.investment.LotAccountingResult;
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
    void shouldCrossFromLongToShortAndBackToLongWithCorrectRealizedPnl() {
        User owner = new User("Position Owner", null);
        Portfolio portfolio = new Portfolio("Trading", "trading", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");

        position.apply(
                InvestmentTransactionSide.BUY,
                new BigDecimal("2.00000000"),
                new BigDecimal("20.00000000"),
                UUID.randomUUID(), Instant.parse("2026-12-20T12:00:00Z"));
        position.apply(
                InvestmentTransactionSide.SELL,
                new BigDecimal("5.00000000"),
                new BigDecimal("100.00000000"),
                new LotAccountingResult(new BigDecimal("20.00000000"), new BigDecimal("60.00000000")),
                UUID.randomUUID(), Instant.parse("2026-12-21T12:00:00Z"));

        assertEquals(new BigDecimal("-3.00000000"), position.getQuantity());
        assertEquals(new BigDecimal("60.00000000"), position.getCostBasis());
        assertEquals(new BigDecimal("20.00000000"), position.getRealizedPnl());

        position.apply(
                InvestmentTransactionSide.BUY,
                new BigDecimal("5.00000000"),
                new BigDecimal("75.00000000"),
                new LotAccountingResult(BigDecimal.ZERO.setScale(8), new BigDecimal("60.00000000")),
                UUID.randomUUID(), Instant.parse("2026-12-22T12:00:00Z"));

        assertEquals(new BigDecimal("2.00000000"), position.getQuantity());
        assertEquals(new BigDecimal("30.00000000"), position.getCostBasis());
        assertEquals(new BigDecimal("15.00000000"), position.getAverageCost());
        assertEquals(new BigDecimal("35.00000000"), position.getRealizedPnl());
    }

    @Test
    void shouldOpenShortPositionAndRealizeProfitWhenCovered() {
        User owner = new User("Position Owner", null);
        Portfolio portfolio = new Portfolio("Trading", "trading", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");

        position.apply(
                InvestmentTransactionSide.SELL,
                new BigDecimal("5.00000000"),
                new BigDecimal("50.00000000"),
                new LotAccountingResult(BigDecimal.ZERO.setScale(8), new BigDecimal("50.00000000")),
                UUID.randomUUID(),
                Instant.parse("2026-12-26T12:00:00Z")
        );

        assertEquals(new BigDecimal("-5.00000000"), position.getQuantity());
        assertEquals(new BigDecimal("10.00000000"), position.getAverageCost());
        assertEquals(new BigDecimal("50.00000000"), position.getCostBasis());
        assertEquals(new BigDecimal("0E-8"), position.getRealizedPnl());

        position.updateMarketPrice(
                new BigDecimal("8.00000000"), "BRL",
                Instant.parse("2026-12-26T18:00:00Z"), UUID.randomUUID(),
                Instant.parse("2026-12-26T18:00:01Z"));
        assertEquals(new BigDecimal("-40.00000000"), position.getMarketValue());
        assertEquals(new BigDecimal("10.00000000"), position.getUnrealizedPnl());

        position.apply(
                InvestmentTransactionSide.BUY,
                new BigDecimal("2.00000000"),
                new BigDecimal("14.00000000"),
                new LotAccountingResult(BigDecimal.ZERO.setScale(8), new BigDecimal("20.00000000")),
                UUID.randomUUID(),
                Instant.parse("2026-12-27T12:00:00Z")
        );

        assertEquals(new BigDecimal("-3.00000000"), position.getQuantity());
        assertEquals(new BigDecimal("30.00000000"), position.getCostBasis());
        assertEquals(new BigDecimal("6.00000000"), position.getRealizedPnl());

        position.apply(
                InvestmentTransactionSide.BUY,
                new BigDecimal("3.00000000"),
                new BigDecimal("21.00000000"),
                new LotAccountingResult(BigDecimal.ZERO.setScale(8), new BigDecimal("30.00000000")),
                UUID.randomUUID(),
                Instant.parse("2026-12-28T12:00:00Z")
        );

        assertEquals(new BigDecimal("0E-8"), position.getQuantity());
        assertEquals(new BigDecimal("0E-8"), position.getCostBasis());
        assertEquals(new BigDecimal("15.00000000"), position.getRealizedPnl());
    }
}
