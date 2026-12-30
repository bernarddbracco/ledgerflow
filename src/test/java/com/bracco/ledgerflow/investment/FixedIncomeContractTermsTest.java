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
    void acceptsOptionalIssueAccrualDatesAndSemiannualCoupons() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "IPCA", new BigDecimal("6.5"), ContractedRateUnit.PERCENTAGE_POINTS_PER_YEAR,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1),
                LocalDate.of(2030, 1, 1), 2, "ACT_365", "PERIODIC_INTEREST");

        assertDoesNotThrow(() -> terms.validate(tradeDate));
    }

    @Test
    void rejectsAccrualStartBeforeIssueDate() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "CDI", null, null, LocalDate.of(2024, 2, 1),
                LocalDate.of(2024, 1, 1), LocalDate.of(2030, 1, 1),
                2, "BUSINESS_252", "BULLET");

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }

    @Test
    void rejectsUnsupportedCouponFrequency() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "CDI", null, null, null, null, LocalDate.of(2030, 1, 1),
                3, "BUSINESS_252", "BULLET");

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }

    @Test
    void acceptsAdditionalFixedRateForIndexedBondAndOffshoreYieldConventions() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "IPCA", new BigDecimal("100"), ContractedRateUnit.PERCENTAGE_OF_INDEX,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2),
                LocalDate.of(2030, 1, 1), 2,
                new BigDecimal("7.25"), "CALENDAR_DAYS", "LINEAR",
                "ACT_365", "PERIODIC_INTEREST");

        assertDoesNotThrow(() -> terms.validate(tradeDate));
    }

    @Test
    void acceptsAdditionalFixedRateForCdiBond() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "CDI", new BigDecimal("100"), ContractedRateUnit.PERCENTAGE_OF_INDEX,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2),
                LocalDate.of(2030, 1, 1), 0,
                new BigDecimal("2.0"), null, null,
                "BUSINESS_252", "BULLET");

        assertDoesNotThrow(() -> terms.validate(tradeDate));
    }

    @Test
    void rejectsFixedSpreadWithoutIndexer() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                null, null, null,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2),
                LocalDate.of(2030, 1, 1), 0,
                new BigDecimal("2.0"), null, null,
                "BUSINESS_252", "BULLET");

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }

    @Test
    void acceptsFixedRateForPrefixedBond() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "PREFIXED", null, null,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2),
                LocalDate.of(2030, 1, 1), 0,
                new BigDecimal("12.50"), null, null,
                "ACT_365", "BULLET");

        assertDoesNotThrow(() -> terms.validate(tradeDate));
    }

    @Test
    void rejectsUnsupportedYieldDayBasis() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "CDI", new BigDecimal("100"), ContractedRateUnit.PERCENTAGE_OF_INDEX,
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2),
                LocalDate.of(2030, 1, 1), 2,
                new BigDecimal("2.0"), "TRADING_DAYS", "LINEAR",
                "ACT_365", "PERIODIC_INTEREST");

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }

    @Test
    void rejectsRateWithUnsupportedPrecision() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                null, new BigDecimal("12.12345678901"),
                ContractedRateUnit.PERCENTAGE_POINTS_PER_YEAR, null, null, null);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(tradeDate));
    }

    @Test
    void rejectsIssueDateOnMaturityDate() {
        LocalDate maturity = LocalDate.of(2030, 12, 31);
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                null, null, null, maturity, maturity, maturity,
                null, null, null, null, null, null);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(maturity));
    }

    @Test
    void rejectsAccrualStartDateOnMaturityDate() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2030, 12, 31);
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                null, null, null, issue, maturity, maturity,
                null, null, null, null, null, null);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(maturity));
    }

    @Test
    void acceptsIssueAndAccrualDatesBeforeMaturity() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate accrualStart = LocalDate.of(2025, 1, 20);
        LocalDate maturity = LocalDate.of(2030, 12, 31);
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                null, null, null, issue, accrualStart, maturity,
                null, null, null, null, null, null);

        assertDoesNotThrow(() -> terms.validate(maturity));
    }
}
