package com.bracco.ledgerflow.investment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.user.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class InvestmentTransactionCancellationTest {

    @Test
    void cancellationChangesStatusAndIncrementsRevisionWithoutCreatingAnotherTransaction() {
        User owner = new User("Test owner", null);
        Portfolio portfolio = new Portfolio("Test portfolio", "test", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        InvestmentTransaction transaction = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.BUY,
                new BigDecimal("3.00000000"), new BigDecimal("10.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("30.00000000"),
                new BigDecimal("30.00000000"), "BRL",
                LocalDate.of(2026, 12, 29), LocalDate.of(2026, 12, 30),
                "cancel-test-key", "cancel-test-fingerprint");

        transaction.cancel();

        assertEquals(InvestmentTransactionStatus.CANCELLED, transaction.getStatus());
        assertEquals(2, transaction.getRevision());
        assertEquals(new BigDecimal("3.00000000"), transaction.getQuantity());
    }

    @Test
    void cancellationCannotBeRepeated() {
        User owner = new User("Test owner", null);
        Portfolio portfolio = new Portfolio("Test portfolio", "test", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        InvestmentTransaction transaction = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.BUY,
                new BigDecimal("3.00000000"), new BigDecimal("10.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("30.00000000"),
                new BigDecimal("30.00000000"), "BRL",
                LocalDate.of(2026, 12, 29), LocalDate.of(2026, 12, 30),
                "cancel-test-key-2", "cancel-test-fingerprint-2");

        transaction.cancel();

        assertThrows(IllegalStateException.class, transaction::cancel);
        assertEquals(2, transaction.getRevision());
    }
}
