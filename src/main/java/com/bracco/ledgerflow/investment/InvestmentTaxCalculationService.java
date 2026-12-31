package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Calculates standard fixed-income withholding estimates from the active acquisition lots. */
@Service
public class InvestmentTaxCalculationService {
    private static final int SCALE = 8;
    private final JdbcTemplate jdbc;

    public InvestmentTaxCalculationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public TaxCalculation calculateFixedIncomeSale(
            UUID ownerId, UUID portfolioId, UUID instrumentId, BigDecimal quantity,
            BigDecimal unitPrice, BigDecimal fees, LocalDate tradeDate, String taxRegime,
            LotAllocationMethod allocationMethod) {
        String regime = taxRegime == null || taxRegime.isBlank() ? "STANDARD_REGRESSIVE" : taxRegime;
        if (!List.of("STANDARD_REGRESSIVE", "INCOME_TAX_EXEMPT", "EXEMPT").contains(regime)) {
            throw new IllegalArgumentException("Unsupported fixed-income tax regime");
        }
        List<Map<String, Object>> instrumentRows = jdbc.queryForList(
                "SELECT asset_class FROM investment_instruments WHERE id = ?", instrumentId);
        if (instrumentRows.isEmpty()) {
            return TaxCalculation.unavailable(regime, "Instrument was not found; normal transaction validation will report the error.");
        }
        String assetClass = (String) instrumentRows.getFirst().get("asset_class");
        if (!"FIXED_INCOME".equals(assetClass)) {
            return TaxCalculation.unavailable(regime, "Tax estimate only applies to fixed-income instruments.");
        }
        LotAllocationMethod effectiveMethod = allocationMethod;
        if (effectiveMethod == null) {
            List<Map<String, Object>> portfolioRows = jdbc.queryForList(
                    "SELECT default_lot_allocation_method FROM portfolios WHERE id = ? AND owner_id = ?",
                    portfolioId, ownerId);
            String defaultMethod = portfolioRows.isEmpty() ? null
                    : (String) portfolioRows.getFirst().get("default_lot_allocation_method");
            effectiveMethod = defaultMethod == null ? LotAllocationMethod.FIFO : LotAllocationMethod.valueOf(defaultMethod);
        }
        if (effectiveMethod == LotAllocationMethod.MANUAL) {
            return TaxCalculation.unavailable(regime, "Manual lot selection requires a tax preview with explicit lot allocations.");
        }
        String ordering = effectiveMethod == LotAllocationMethod.LIFO ? "DESC" : "ASC";
        List<Map<String, Object>> lots = jdbc.queryForList("""
                SELECT id, acquisition_date, quantity_remaining, remaining_cost_basis
                  FROM investment_lots
                 WHERE owner_id = ? AND portfolio_id = ? AND instrument_id = ?
                   AND superseded_at IS NULL AND quantity_remaining > 0
                   AND origin <> 'SHORT_OPENING' AND acquisition_date <= ?
                 ORDER BY acquisition_date %s, created_at %s, id %s
                """.formatted(ordering, ordering, ordering), ownerId, portfolioId, instrumentId, tradeDate);
        if (effectiveMethod == LotAllocationMethod.LOWEST_TAX) {
            lots.sort(java.util.Comparator
                    .comparing((Map<String, Object> lot) ->
                            ((BigDecimal) lot.get("remaining_cost_basis"))
                                    .divide((BigDecimal) lot.get("quantity_remaining"), SCALE, RoundingMode.HALF_UP))
                    .reversed()
                    .thenComparing(lot -> (LocalDate) lot.get("acquisition_date"))
                    .thenComparing(lot -> lot.get("id").toString()));
        }
        if (lots.isEmpty()) {
            return TaxCalculation.unavailable(regime, "No active acquisition lots are available for tax calculation.");
        }

        BigDecimal remaining = quantity;
        BigDecimal totalIof = BigDecimal.ZERO;
        BigDecimal totalIr = BigDecimal.ZERO;
        List<String> details = new ArrayList<>();
        for (Map<String, Object> lot : lots) {
            if (remaining.signum() <= 0) break;
            BigDecimal available = (BigDecimal) lot.get("quantity_remaining");
            BigDecimal selected = remaining.min(available);
            BigDecimal costBasis = selected.compareTo(available) == 0
                    ? (BigDecimal) lot.get("remaining_cost_basis")
                    : ((BigDecimal) lot.get("remaining_cost_basis")).multiply(selected)
                        .divide(available, SCALE, RoundingMode.HALF_UP);
            BigDecimal gross = selected.multiply(unitPrice).setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal allocatedFees = fees.multiply(selected)
                    .divide(quantity, SCALE, RoundingMode.HALF_UP);
            BigDecimal netProceeds = gross.subtract(allocatedFees).max(BigDecimal.ZERO);
            BigDecimal gain = netProceeds.subtract(costBasis).max(BigDecimal.ZERO);
            LocalDate acquisitionDate = (LocalDate) lot.get("acquisition_date");
            long holdingDays = ChronoUnit.DAYS.between(acquisitionDate, tradeDate);
            if (holdingDays < 0) {
                return TaxCalculation.unavailable(regime, "Trade date precedes an acquisition date.");
            }
            boolean iofExempt = "EXEMPT".equals(regime);
            boolean incomeTaxExempt = "EXEMPT".equals(regime) || "INCOME_TAX_EXEMPT".equals(regime);
            BigDecimal iof = iofExempt ? BigDecimal.ZERO.setScale(SCALE)
                    : BrazilianInvestmentTaxRates.calculateIof(gain, holdingDays);
            BigDecimal ir = incomeTaxExempt ? BigDecimal.ZERO.setScale(SCALE)
                    : BrazilianInvestmentTaxRates.calculateIncomeTax(gain, iof, holdingDays);
            totalIof = totalIof.add(iof);
            totalIr = totalIr.add(ir);
            details.add("{\"lotId\":\"" + lot.get("id") + "\",\"acquisitionDate\":\""
                    + acquisitionDate + "\",\"holdingDays\":" + holdingDays
                    + ",\"quantity\":" + selected.toPlainString()
                    + ",\"allocatedCostBasis\":" + costBasis.toPlainString()
                    + ",\"netProceeds\":" + netProceeds.toPlainString()
                    + ",\"taxableGain\":" + gain.toPlainString()
                    + ",\"iofRate\":" + (iofExempt ? "0" : BrazilianInvestmentTaxRates.iofRate(holdingDays).toPlainString())
                    + ",\"calculatedIof\":" + iof.toPlainString()
                    + ",\"incomeTaxRate\":" + (incomeTaxExempt ? "0" : BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(holdingDays).toPlainString())
                    + ",\"calculatedIncomeTax\":" + ir.toPlainString() + "}");
            remaining = remaining.subtract(selected);
        }
        if (remaining.signum() > 0) {
            return TaxCalculation.unavailable(regime, "The sale exceeds the quantity available in acquisition lots.");
        }
        String json = "{\"taxRegime\":\"" + regime + "\",\"allocations\":["
                + String.join(",", details) + "]}";
        return new TaxCalculation(true, totalIr.setScale(SCALE, RoundingMode.HALF_UP),
                totalIof.setScale(SCALE, RoundingMode.HALF_UP), regime, json, null);
    }

    public record TaxCalculation(boolean available, BigDecimal incomeTax, BigDecimal iof,
            String taxRegime, String details, String warning) {
        public static TaxCalculation unavailable(String regime, String warning) {
            return new TaxCalculation(false, null, null, regime, null, warning);
        }
    }
}
