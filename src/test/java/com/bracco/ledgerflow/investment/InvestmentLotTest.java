package com.bracco.ledgerflow.investment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.user.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class InvestmentLotTest {

    @Test
    void shouldAllocateProportionallyAndConsumeAllRemainingCostOnFinalAllocation() {
        User owner = new User("Lot Owner", null);
        Portfolio portfolio = new Portfolio("Fixed Income", "fixed income", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "CDB-001", "cdb-001", "CDB", AssetClass.FIXED_INCOME,
                "BRL", null, "Bank", null, LocalDate.of(2030, 1, 1));
        InvestmentTransaction purchase = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.BUY,
                new BigDecimal("3.00000000"), new BigDecimal("33.33333333"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("99.99999999"),
                new BigDecimal("99.99999999"), "BRL",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2),
                "buy-rounding", "fingerprint");
        InvestmentLot lot = new InvestmentLot(purchase);

        BigDecimal first = lot.allocate(new BigDecimal("1.00000000"));
        BigDecimal second = lot.allocate(new BigDecimal("1.00000000"));
        BigDecimal finalAllocation = lot.allocate(new BigDecimal("1.00000000"));

        assertEquals(new BigDecimal("33.33333333"), first);
        assertEquals(new BigDecimal("33.33333333"), second);
        assertEquals(new BigDecimal("33.33333333"), finalAllocation);
        assertEquals(new BigDecimal("0E-8"), lot.getQuantityRemaining());
        assertEquals(new BigDecimal("0E-8"), lot.getRemainingCostBasis());
    }
}
