package com.bracco.ledgerflow.fund;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FundIncomeInvestorProfileTaxTest {
    @Test
    void nonStandardFundOrInvestorProfileNeverFallsBackToBrazilianResidentIndividualRates() {
        FundIncomeEventController controller =
                new FundIncomeEventController(null, null, null, null, null);

        FundIncomeEventController.TaxAmounts tax = controller.calculateTax(
                UUID.randomUUID(),
                LocalDate.of(2026, 12, 31),
                LocalDate.of(2026, 1, 1),
                new BigDecimal("100.00"),
                UUID.randomUUID(),
                UUID.randomUUID(),
                true,
                true,
                true);

        assertNull(tax.ruleId());
        assertEquals(BigDecimal.ZERO, tax.rate());
        assertEquals(BigDecimal.ZERO, tax.incomeTax());
        assertEquals(BigDecimal.ZERO, tax.iof());
    }
}

