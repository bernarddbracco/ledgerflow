package com.bracco.ledgerflow.investment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FixedIncomeContractTermsTest {
    private final LocalDate tradeDate = LocalDate.of(2026, 12, 26);

    @Test
    void acceptsACompleteFixedIncomeContract() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "CDI", new BigDecimal("110.0000000000"),
                ContractedRateUnit.PERCENTAGE_OF_INDEX,
                LocalDate.of(2029, 12, 31), "BUSINESS_252", "BULLET");

        assertDoesNotThrow(() -> terms.validate(tradeDate));
    }

    @Test
    void rejectsRateWithoutExplicitUnit() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "CDI", new BigDecimal("110"), null, null, null, null);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }

    @Test
    void rejectsMaturityBeforePurchaseDate() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                null, null, null, LocalDate.of(2026, 12, 25), null, null);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }

    @Test
    void rejectsUnsupportedDayCountConvention() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                null, null, null, null, "ACT_366", null);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }

    @Test
    void rejectsRateWithUnsupportedPrecision() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                null, new BigDecimal("12.12345678901"),
                ContractedRateUnit.PERCENTAGE_POINTS_PER_YEAR, null, null, null);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }
}
