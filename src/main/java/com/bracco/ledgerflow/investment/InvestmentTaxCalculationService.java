package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.bracco.ledgerflow.investor.InvestorTaxSettingsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Calculates standard fixed-income withholding estimates from the active acquisition lots. */
@Service
public class InvestmentTaxCalculationService {
    private static final int SCALE = 8;
    private final JdbcTemplate jdbc;
    private final InvestorTaxSettingsService investorTaxSettingsService;

    @Autowired
    public InvestmentTaxCalculationService(JdbcTemplate jdbc, InvestorTaxSettingsService investorTaxSettingsService) {
        this.jdbc = jdbc;
        this.investorTaxSettingsService = investorTaxSettingsService;
    }

    public InvestmentTaxCalculationService(JdbcTemplate jdbc) {
        this(jdbc, null);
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
        if (!isBrazilianResidentIndividual(ownerId, portfolioId)) {
            return TaxCalculation.unavailable(regime,
                    "Automatic Brazilian fixed-income sale tax estimates require a linked Brazilian tax-resident individual investor; other profiles need reviewed actual tax values.");
        }
        if (!isBrazilianDomesticBond(instrumentId)) {
            return TaxCalculation.unavailable(regime,
                    "Automatic Brazilian fixed-income sale tax estimates are restricted to bonds issued in Brazil; international bond sale tax requires currency and foreign-investment tax review.");
        }
        InvestorTaxSettingsService.TaxSettings investorSettings = effectiveSettings(ownerId, portfolioId, tradeDate);
        boolean investorIncomeTaxEnabled = investorSettings.incomeTaxEnabled();
        boolean investorIofEnabled = investorSettings.iofEnabled();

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
            BigDecimal iof = iofExempt || !investorIofEnabled ? BigDecimal.ZERO.setScale(SCALE)
                    : BrazilianInvestmentTaxRates.calculateIof(gain, holdingDays);
            BigDecimal ir = incomeTaxExempt || !investorIncomeTaxEnabled ? BigDecimal.ZERO.setScale(SCALE)
                    : BrazilianInvestmentTaxRates.calculateIncomeTax(gain, iof, holdingDays);
            totalIof = totalIof.add(iof);
            totalIr = totalIr.add(ir);
            details.add("{\"lotId\":\"" + lot.get("id") + "\",\"acquisitionDate\":\""
                    + acquisitionDate + "\",\"holdingDays\":" + holdingDays
                    + ",\"quantity\":" + selected.toPlainString()
                    + ",\"allocatedCostBasis\":" + costBasis.toPlainString()
                    + ",\"netProceeds\":" + netProceeds.toPlainString()
                    + ",\"taxableGain\":" + gain.toPlainString()
                    + ",\"iofRate\":" + (iofExempt || !investorIofEnabled ? "0" : BrazilianInvestmentTaxRates.iofRate(holdingDays).toPlainString())
                    + ",\"calculatedIof\":" + iof.toPlainString()
                    + ",\"incomeTaxRate\":" + (incomeTaxExempt || !investorIncomeTaxEnabled ? "0" : BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(holdingDays).toPlainString())
                    + ",\"calculatedIncomeTax\":" + ir.toPlainString() + "}");
            remaining = remaining.subtract(selected);
        }
        if (remaining.signum() > 0) {
            return TaxCalculation.unavailable(regime, "The sale exceeds the quantity available in acquisition lots.");
        }
        String json = "{\"taxRegime\":\"" + regime
                + "\",\"investorTaxSettingsId\":" + (investorSettings.id() == null ? "null" : "\"" + investorSettings.id() + "\"")
                + ",\"investorIncomeTaxEnabled\":" + investorIncomeTaxEnabled
                + ",\"investorIofEnabled\":" + investorIofEnabled + ",\"allocations\":["
                + String.join(",", details) + "]}";
        return new TaxCalculation(true, totalIr.setScale(SCALE, RoundingMode.HALF_UP),
                totalIof.setScale(SCALE, RoundingMode.HALF_UP), regime, json, null);
    }

    /**
     * Recalculates a corrected sale from its rebuilt, authoritative lot allocations.
     * The correction projection rebuild is synchronous, so allocations reflect the corrected operation.
     */
    public TaxCalculation calculateFromTransactionAllocations(
            UUID ownerId, UUID transactionId, LocalDate tradeDate, BigDecimal quantity,
            BigDecimal unitPrice, BigDecimal fees, String fixedIncomeTaxRegime) {
        List<Map<String, Object>> transactionRows = jdbc.queryForList("""
                SELECT tx.portfolio_id, tx.instrument_id, instrument.asset_class
                  FROM investment_transactions tx
                  JOIN investment_instruments instrument ON instrument.id = tx.instrument_id
                 WHERE tx.id = ? AND tx.owner_id = ? AND tx.side = 'SELL'
                """, transactionId, ownerId);
        if (transactionRows.isEmpty()) {
            return TaxCalculation.unavailable(fixedIncomeTaxRegime,
                    "Corrected sale or its instrument was not found.");
        }
        Map<String, Object> transaction = transactionRows.getFirst();
        UUID portfolioId = (UUID) transaction.get("portfolio_id");
        UUID instrumentId = (UUID) transaction.get("instrument_id");
        String assetClass = (String) transaction.get("asset_class");
        InvestorTaxSettingsService.TaxSettings investorSettings = effectiveSettings(ownerId, portfolioId, tradeDate);
        boolean investorIncomeTaxEnabled = investorSettings.incomeTaxEnabled();
        boolean investorIofEnabled = investorSettings.iofEnabled();
        boolean fixedIncome = "FIXED_INCOME".equals(assetClass);
        boolean fund = List.of("INVESTMENT_FUND", "ETF", "REAL_ESTATE_FUND").contains(assetClass);
        if (!fixedIncome && !fund) {
            return TaxCalculation.unavailable(null, "Automatic tax calculation is not configured for this asset class.");
        }
        if (!isBrazilianResidentIndividual(ownerId, portfolioId)) {
            return TaxCalculation.unavailable(fixedIncomeTaxRegime,
                    "Automatic Brazilian sale tax estimates require a linked Brazilian tax-resident individual investor; other profiles need reviewed actual tax values.");
        }
        if (fund && !isOnshoreFund(instrumentId)) {
            return TaxCalculation.unavailable(null,
                    "Automatic Brazilian fund sale tax estimates are restricted to onshore funds; offshore fund tax requires jurisdiction-specific review.");
        }
        if (fixedIncome && !isBrazilianDomesticBond(instrumentId)) {
            return TaxCalculation.unavailable(fixedIncomeTaxRegime,
                    "Automatic Brazilian fixed-income sale tax estimates are restricted to domestic bonds; international bond sale tax requires currency and foreign-investment tax review.");
        }

        List<Map<String, Object>> allocations = jdbc.queryForList("""
                SELECT allocation.investment_lot_id, allocation.quantity,
                       allocation.allocated_cost_basis, lot.acquisition_date
                  FROM investment_lot_allocations allocation
                  JOIN investment_lots lot ON lot.id = allocation.investment_lot_id
                 WHERE allocation.investment_transaction_id = ?
                   AND lot.owner_id = ? AND lot.superseded_at IS NULL
                 ORDER BY lot.acquisition_date, allocation.investment_lot_id
                """, transactionId, ownerId);
        if (allocations.isEmpty()) {
            return TaxCalculation.unavailable(fixedIncomeTaxRegime,
                    "Corrected operation has no rebuilt lot allocations yet.");
        }

        String regime = fixedIncomeTaxRegime == null || fixedIncomeTaxRegime.isBlank()
                ? "STANDARD_REGRESSIVE" : fixedIncomeTaxRegime;
        Map<String, Object> fundRule = null;
        if (fund) {
            List<Map<String, Object>> rules = jdbc.queryForList("""
                    SELECT income_tax_rate, tax_regime, iof_enabled
                      FROM fund_tax_rules
                     WHERE instrument_id = ? AND review_status = 'CONFIRMED'
                       AND effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                     ORDER BY version_number DESC LIMIT 1
                    """, instrumentId, tradeDate, tradeDate);
            if (rules.isEmpty()) {
                return TaxCalculation.unavailable(null, "No confirmed fund tax rule covers the corrected trade date.");
            }
            fundRule = rules.getFirst();
        }

        BigDecimal totalIof = BigDecimal.ZERO;
        BigDecimal totalIr = BigDecimal.ZERO;
        List<String> details = new ArrayList<>();
        List<UUID> lotIds = new ArrayList<>();
        for (Map<String, Object> allocation : allocations) {
            UUID lotId = (UUID) allocation.get("investment_lot_id");
            BigDecimal selected = (BigDecimal) allocation.get("quantity");
            BigDecimal costBasis = (BigDecimal) allocation.get("allocated_cost_basis");
            LocalDate acquisitionDate = (LocalDate) allocation.get("acquisition_date");
            long holdingDays = ChronoUnit.DAYS.between(acquisitionDate, tradeDate);
            if (holdingDays < 0) {
                return TaxCalculation.unavailable(regime, "Corrected trade date precedes an allocated lot acquisition date.");
            }
            BigDecimal gross = selected.multiply(unitPrice).setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal allocatedFees = fees.multiply(selected).divide(quantity, SCALE, RoundingMode.HALF_UP);
            BigDecimal netProceeds = gross.subtract(allocatedFees).max(BigDecimal.ZERO);
            BigDecimal gain = netProceeds.subtract(costBasis).max(BigDecimal.ZERO);

            BigDecimal iof;
            BigDecimal rate;
            if (fixedIncome) {
                if (!List.of("STANDARD_REGRESSIVE", "INCOME_TAX_EXEMPT", "EXEMPT").contains(regime)) {
                    return TaxCalculation.unavailable(regime, "Unsupported fixed-income tax regime.");
                }
                boolean iofExempt = "EXEMPT".equals(regime);
                boolean irExempt = iofExempt || "INCOME_TAX_EXEMPT".equals(regime);
                iof = iofExempt || !investorIofEnabled ? BigDecimal.ZERO.setScale(SCALE)
                        : BrazilianInvestmentTaxRates.calculateIof(gain, holdingDays);
                rate = irExempt || !investorIncomeTaxEnabled ? BigDecimal.ZERO
                        : BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(holdingDays);
            } else {
                String fundRegime = (String) fundRule.get("tax_regime");
                BigDecimal fallbackRate = (BigDecimal) fundRule.get("income_tax_rate");
                boolean iofEnabled = investorIofEnabled && Boolean.TRUE.equals(fundRule.get("iof_enabled"));
                iof = iofEnabled ? BrazilianInvestmentTaxRates.calculateIof(gain, holdingDays)
                        : BigDecimal.ZERO.setScale(SCALE);
                rate = investorIncomeTaxEnabled
                        ? resolveFundIncomeTaxRate(fundRegime, holdingDays, fallbackRate, tradeDate)
                        : BigDecimal.ZERO;
                if (rate == null) {
                    return TaxCalculation.unavailable(fundRegime,
                            "No confirmed income-tax rate covers an allocated fund lot.");
                }
            }
            BigDecimal ir = gain.subtract(iof).max(BigDecimal.ZERO)
                    .multiply(rate).setScale(SCALE, RoundingMode.HALF_UP);
            totalIof = totalIof.add(iof);
            totalIr = totalIr.add(ir);
            lotIds.add(lotId);
            BigDecimal comeCotasCredit = BigDecimal.ZERO;
            if (fund && investorIncomeTaxEnabled) {
                List<BigDecimal> credits = jdbc.queryForList("""
                        SELECT COALESCE(SUM(snapshot.come_cotas_advance), 0)
                          FROM investment_lot_tax_snapshots snapshot
                         WHERE snapshot.owner_id = ? AND snapshot.investment_lot_id = ?
                           AND snapshot.snapshot_date = (
                               SELECT MAX(previous.snapshot_date)
                                 FROM investment_lot_tax_snapshots previous
                                WHERE previous.owner_id = snapshot.owner_id
                                  AND previous.investment_lot_id = snapshot.investment_lot_id
                                  AND previous.snapshot_date <= ?)
                        """, BigDecimal.class, ownerId, lotId, tradeDate);
                if (!credits.isEmpty() && credits.getFirst() != null) comeCotasCredit = credits.getFirst();
            }
            details.add("{\"lotId\":\"" + lotId + "\",\"acquisitionDate\":\"" + acquisitionDate
                    + "\",\"holdingDays\":" + holdingDays + ",\"quantity\":" + selected.toPlainString()
                    + ",\"allocatedCostBasis\":" + costBasis.toPlainString()
                    + ",\"netProceeds\":" + netProceeds.toPlainString()
                    + ",\"taxableGain\":" + gain.toPlainString()
                    + ",\"iofRate\":" + (iof.signum() == 0 ? "0" : BrazilianInvestmentTaxRates.iofRate(holdingDays).toPlainString())
                    + ",\"calculatedIof\":" + iof.toPlainString()
                    + ",\"incomeTaxRate\":" + rate.toPlainString()
                    + ",\"calculatedIncomeTax\":" + ir.toPlainString()
                    + ",\"comeCotasCredit\":" + comeCotasCredit.toPlainString() + "}");
        }
        String json = "{\"assetClass\":\"" + assetClass + "\",\"taxRegime\":\""
                + (fund ? fundRule.get("tax_regime") : regime)
                + "\",\"investorTaxSettingsId\":" + (investorSettings.id() == null ? "null" : "\"" + investorSettings.id() + "\"")
                + ",\"investorIncomeTaxEnabled\":" + investorIncomeTaxEnabled
                + ",\"investorIofEnabled\":" + investorIofEnabled + ",\"allocations\":["
                + String.join(",", details) + "]}";
        return new TaxCalculation(true, totalIr.setScale(SCALE, RoundingMode.HALF_UP),
                totalIof.setScale(SCALE, RoundingMode.HALF_UP), fixedIncome ? regime : null, json, null);
    }

    private boolean isBrazilianResidentIndividual(UUID ownerId, UUID portfolioId) {
        List<Map<String, Object>> profiles = jdbc.queryForList("""
                SELECT i.type, i.tax_residency_status, i.tax_residence_country_code
                  FROM public.portfolios p
                  JOIN public.investors i ON i.id = p.investor_id AND i.owner_id = p.owner_id
                 WHERE p.id = ? AND p.owner_id = ?
                """, portfolioId, ownerId);
        if (profiles.isEmpty()) return false;
        Map<String, Object> profile = profiles.getFirst();
        return "INDIVIDUAL".equals(profile.get("type"))
                && "BRAZIL_RESIDENT".equals(profile.get("tax_residency_status"))
                && "BR".equals(profile.get("tax_residence_country_code"));
    }

    private boolean isOnshoreFund(UUID instrumentId) {
        List<String> domiciles = jdbc.queryForList("""
                SELECT fund_domicile FROM public.investment_instruments
                 WHERE id = ? AND asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND')
                """, String.class, instrumentId);
        return !domiciles.isEmpty() && "ONSHORE".equals(domiciles.getFirst());
    }

    private boolean isBrazilianDomesticBond(UUID instrumentId) {
        List<String> countries = jdbc.queryForList("""
                SELECT issuer_country_code FROM public.bonds WHERE instrument_id = ?
                """, String.class, instrumentId);
        return !countries.isEmpty() && "BR".equals(countries.getFirst());
    }

    private InvestorTaxSettingsService.TaxSettings effectiveSettings(
            UUID ownerId, UUID portfolioId, LocalDate date) {
        if (investorTaxSettingsService == null) {
            return new InvestorTaxSettingsService.TaxSettings(null, true, true, null, null, null, null);
        }
        List<UUID> investorIds = jdbc.queryForList("""
                SELECT investor_id FROM portfolios
                 WHERE id = ? AND owner_id = ? AND investor_id IS NOT NULL
                """, UUID.class, portfolioId, ownerId);
        return investorIds.isEmpty()
                ? new InvestorTaxSettingsService.TaxSettings(null, true, true, null, null, null, null)
                : investorTaxSettingsService.effective(investorIds.getFirst(), ownerId, date);
    }

    private BigDecimal resolveFundIncomeTaxRate(
            String taxRegime, long holdingDays, BigDecimal fallbackRate, LocalDate referenceDate) {
        if (taxRegime == null) return null;
        if ("EXEMPT".equals(taxRegime)) return BigDecimal.ZERO;
        if ("FIXED".equals(taxRegime) || "CUSTOM".equals(taxRegime)) return fallbackRate;
        String bracketRegime = "SHORT_TERM".equals(taxRegime) ? "SHORT_TERM" : "LONG_TERM";
        List<BigDecimal> rates = jdbc.queryForList("""
                SELECT income_tax_rate FROM fund_tax_rate_brackets
                 WHERE tax_regime = ? AND min_holding_days <= ?
                   AND (max_holding_days IS NULL OR max_holding_days >= ?)
                   AND effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                   AND review_status = 'CONFIRMED'
                 ORDER BY effective_from DESC LIMIT 1
                """, BigDecimal.class, bracketRegime, holdingDays, holdingDays, referenceDate, referenceDate);
        if (rates.isEmpty() && "REGRESSIVE".equals(taxRegime)) {
            return resolveFundIncomeTaxRate("LONG_TERM", holdingDays, fallbackRate, referenceDate);
        }
        return rates.isEmpty() ? null : rates.getFirst();
    }

    public record TaxCalculation(boolean available, BigDecimal incomeTax, BigDecimal iof,
            String taxRegime, String details, String warning) {
        public static TaxCalculation unavailable(String regime, String warning) {
            return new TaxCalculation(false, null, null, regime, null, warning);
        }
    }
}
