package com.bracco.ledgerflow.fund;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class FundIncomeEventControllerTest {

    private final FundIncomeEventController controller =
            new FundIncomeEventController(null, null, null, null);

    @Test
    void shouldUseTotalPuAsThePrimaryPerUnitIncomeAmount() {
        var request = request(FundIncomeEventController.FundIncomeEventType.INTEREST,
                new BigDecimal("1.25"), null, null, null, null);

        var result = controller.resolvePu(request);

        assertEquals(new BigDecimal("1.25000000"), result.total());
        assertEquals(new BigDecimal("1.25000000"), result.interest());
        assertEquals(new BigDecimal("0E-8"), result.amortization());
        assertEquals(new BigDecimal("100.000000"), result.interestPercent());
        assertEquals(new BigDecimal("0.000000"), result.amortizationPercent());
    }

    @Test
    void shouldDeriveTheMissingPuComponentAndPercentages() {
        var request = request(FundIncomeEventController.FundIncomeEventType.DISTRIBUTION,
                new BigDecimal("2.00"), new BigDecimal("0.75"), null, null, null);

        var result = controller.resolvePu(request);

        assertEquals(new BigDecimal("2.00000000"), result.total());
        assertEquals(new BigDecimal("0.75000000"), result.interest());
        assertEquals(new BigDecimal("1.25000000"), result.amortization());
        assertEquals(new BigDecimal("37.500000"), result.interestPercent());
        assertEquals(new BigDecimal("62.500000"), result.amortizationPercent());
    }

    @Test
    void shouldDerivePuComponentsFromPercentages() {
        var request = request(FundIncomeEventController.FundIncomeEventType.DISTRIBUTION,
                new BigDecimal("2.00"), null, null,
                new BigDecimal("30"), new BigDecimal("70"));

        var result = controller.resolvePu(request);

        assertEquals(new BigDecimal("0.60000000"), result.interest());
        assertEquals(new BigDecimal("1.40000000"), result.amortization());
    }

    @Test
    void shouldDefaultFundAmortizationToFifteenPercentInterestAndEightyFivePercentPrincipal() {
        var request = request(FundIncomeEventController.FundIncomeEventType.AMORTIZATION,
                new BigDecimal("2.00"), null, null, null, null);

        var result = controller.resolvePu(request);

        assertEquals(new BigDecimal("0.30000000"), result.interest());
        assertEquals(new BigDecimal("1.70000000"), result.amortization());
        assertEquals(new BigDecimal("15.000000"), result.interestPercent());
        assertEquals(new BigDecimal("85.000000"), result.amortizationPercent());
        assertEquals("MANUAL", result.interestPercentMode());
    }

    @Test
    void shouldRejectPuComponentsThatDoNotReconcileToTotalPu() {
        var request = request(FundIncomeEventController.FundIncomeEventType.DISTRIBUTION,
                new BigDecimal("2.00"), new BigDecimal("0.80"), new BigDecimal("1.30"), null, null);

        assertThrows(ResponseStatusException.class, () -> controller.resolvePu(request));
    }

    private FundIncomeEventController.CreateFundIncomeEventRequest request(
            FundIncomeEventController.FundIncomeEventType type,
            BigDecimal totalPu, BigDecimal interestPu, BigDecimal amortizationPu,
            BigDecimal interestPercent, BigDecimal amortizationPercent) {
        return new FundIncomeEventController.CreateFundIncomeEventRequest(
                java.util.UUID.randomUUID(), type, "Distribution test",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10),
                LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 20),
                "BRL", totalPu, interestPu, amortizationPu,
                interestPercent, amortizationPercent, List.of());
    }
}
