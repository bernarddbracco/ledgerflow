package com.bracco.ledgerflow.investment;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FixedIncomeContractTermsTest {

    @Test
    void rejectsIssueDateOnMaturityDate() {
        LocalDate maturity = LocalDate.of(2030, 12, 31);
        FixedIncomeContractTerms terms = terms(maturity, maturity, maturity);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(maturity));
    }

    @Test
    void rejectsAccrualStartDateOnMaturityDate() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = LocalDate.of(2030, 12, 31);
        FixedIncomeContractTerms terms = terms(issue, maturity, maturity);

        assertThrows(IllegalArgumentException.class, () -> terms.validate(maturity));
    }

    @Test
    void acceptsIssueAndAccrualDatesBeforeMaturity() {
        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate accrualStart = LocalDate.of(2025, 1, 20);
        LocalDate maturity = LocalDate.of(2030, 12, 31);
        FixedIncomeContractTerms terms = terms(issue, accrualStart, maturity);

        terms.validate(maturity);
    }

    private FixedIncomeContractTerms terms(LocalDate issue, LocalDate accrualStart, LocalDate maturity) {
        return new FixedIncomeContractTerms(
                null, null, null, issue, accrualStart, maturity,
                null, null, null, null, null, null);
    }
}
