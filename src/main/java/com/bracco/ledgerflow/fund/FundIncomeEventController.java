package com.bracco.ledgerflow.fund;

import com.bracco.ledgerflow.investment.BrazilianInvestmentTaxRates;
import com.bracco.ledgerflow.investor.InvestorTaxSettingsService;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotOrigin;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.portfolio.PortfolioCashEntryType;
import com.bracco.ledgerflow.portfolio.PortfolioCashLedgerService;
import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/fund-income-events")
public class FundIncomeEventController {
    private static final int SCALE = 8;

    private final JdbcTemplate jdbc;
    private final CurrentUserService users;
    private final InvestmentLotRepository lots;
    private final PortfolioCashLedgerService cashLedger;
    private final InvestorTaxSettingsService investorTaxSettingsService;

    public FundIncomeEventController(JdbcTemplate jdbc, CurrentUserService users,
            InvestmentLotRepository lots, PortfolioCashLedgerService cashLedger,
            InvestorTaxSettingsService investorTaxSettingsService) {
        this.jdbc = jdbc;
        this.users = users;
        this.lots = lots;
        this.cashLedger = cashLedger;
        this.investorTaxSettingsService = investorTaxSettingsService;
    }

    @GetMapping
    public List<Map<String, Object>> list(@AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        return jdbc.queryForList("""
                SELECT e.id, e.instrument_id AS "instrumentId", i.name AS "instrumentName",
                       e.currency AS "currency", e.event_type AS "eventType", e.nickname, e.announced_date AS "announcedDate",
                       e.record_date AS "recordDate", e.ex_date AS "exDate",
                       e.payment_date AS "paymentDate", e.total_pu AS "totalPu",
                       e.interest_pu AS "interestPu", e.amortization_pu AS "amortizationPu",
                       e.interest_percent AS "interestPercent", e.amortization_percent AS "amortizationPercent",
                       e.interest_percent_mode AS "interestPercentMode", e.interest_percent_rule_id AS "interestPercentRuleId",
                       e.created_at AS "createdAt",
                       COALESCE(SUM(p.gross_amount), 0) AS "grossAmount",
                       COUNT(p.id) AS "portfoliosAffected"
                  FROM public.fund_income_events e
                  JOIN public.investment_instruments i ON i.id = e.instrument_id
                  LEFT JOIN public.fund_income_event_portfolios p ON p.event_id = e.id
                 WHERE e.owner_id = ?
                 GROUP BY e.id, i.name
                 ORDER BY e.payment_date DESC, e.created_at DESC
                 LIMIT 500
                """, owner.getId());
    }

    @GetMapping("/{eventId}")
    public Map<String, Object> detail(@PathVariable UUID eventId,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        List<Map<String, Object>> events = jdbc.queryForList("""
                SELECT id, instrument_id AS "instrumentId", currency AS "currency", event_type AS "eventType", nickname,
                       announced_date AS "announcedDate", record_date AS "recordDate",
                       ex_date AS "exDate", payment_date AS "paymentDate", total_pu AS "totalPu",
                       interest_pu AS "interestPu", amortization_pu AS "amortizationPu",
                       interest_percent AS "interestPercent", amortization_percent AS "amortizationPercent",
                       interest_percent_mode AS "interestPercentMode", interest_percent_rule_id AS "interestPercentRuleId",
                       created_at AS "createdAt"
                  FROM public.fund_income_events WHERE id = ? AND owner_id = ?
                """, eventId, owner.getId());
        if (events.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fund income event not found");
        Map<String, Object> result = new HashMap<>(events.getFirst());
        result.put("portfolios", jdbc.queryForList("""
                SELECT p.id, p.portfolio_id AS "portfolioId", pf.name AS "portfolioName",
                       p.eligible_quantity AS "eligibleQuantity", p.gross_amount AS "grossAmount",
                       p.interest_amount AS "interestAmount", p.amortization_amount AS "amortizationAmount",
                       p.calculated_income_tax AS "calculatedIncomeTax", p.calculated_iof AS "calculatedIof",
                       p.actual_income_tax AS "actualIncomeTax", p.actual_iof AS "actualIof",
                       p.tax_source AS "taxSource", p.tax_reason AS "taxReason",
                       p.tax_evidence_reference AS "taxEvidenceReference",
                       p.investor_tax_settings_id AS "investorTaxSettingsId",
                       p.investor_income_tax_enabled AS "investorIncomeTaxEnabled",
                       p.investor_iof_enabled AS "investorIofEnabled",
                       p.investor_nationality_country_code AS "investorNationalityCountryCode",
                       p.investor_type AS "investorType",
                       p.investor_tax_residency_status AS "investorTaxResidencyStatus",
                       p.investor_tax_residence_country_code AS "investorTaxResidenceCountryCode"
                  FROM public.fund_income_event_portfolios p
                  JOIN public.portfolios pf ON pf.id = p.portfolio_id
                 WHERE p.event_id = ? AND p.owner_id = ?
                 ORDER BY pf.name
                """, eventId, owner.getId()));
        return result;
    }

    @PostMapping
    @Transactional
    public Map<String, Object> create(@Valid @RequestBody CreateFundIncomeEventRequest request,
            @AuthenticationPrincipal Object principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        User owner = users.getAuthenticatedUser(principal);
        validateDates(request);
        String currency = normalizeCurrency(request.currency());
        String instrumentCurrency = requireFund(request.instrumentId());
        if (!currency.equals(instrumentCurrency)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Event currency must match the fund instrument currency");
        }
        PuBreakdown pu = resolvePu(request);
        String key = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (key.isBlank() || key.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key header is required");
        }
        String fingerprint = fingerprint(request, pu, currency);
        List<Map<String, Object>> existing = jdbc.queryForList("""
                SELECT id, request_fingerprint FROM public.fund_income_events
                 WHERE owner_id = ? AND idempotency_key = ?
                """, owner.getId(), key);
        if (!existing.isEmpty()) {
            if (!fingerprint.equals(existing.getFirst().get("request_fingerprint"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Idempotency key was already used with a different fund income event");
            }
            return detail((UUID) existing.getFirst().get("id"), principal);
        }

        validateManualTaxes(request.manualTaxes());
        UUID eventId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO public.fund_income_events (
                    id, owner_id, instrument_id, currency, event_type, nickname, announced_date,
                    record_date, ex_date, payment_date, total_pu, interest_pu, amortization_pu,
                    interest_percent, amortization_percent, interest_percent_mode, interest_percent_rule_id,
                    idempotency_key, request_fingerprint
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, eventId, owner.getId(), request.instrumentId(), currency, request.eventType().name(),
                request.nickname().trim(), request.announcedDate(), request.recordDate(), request.exDate(),
                request.paymentDate(), pu.total(), pu.interest(), pu.amortization(),
                pu.interestPercent(), pu.amortizationPercent(), pu.interestPercentMode(),
                pu.interestPercentRuleId(), key, fingerprint);

        Map<UUID, ManualTaxInput> manualTaxes = new HashMap<>();
        if (request.manualTaxes() != null) {
            request.manualTaxes().forEach(value -> manualTaxes.put(value.portfolioId(), value));
        }
        List<UUID> portfolioIds = jdbc.queryForList("""
                SELECT DISTINCT portfolio_id FROM public.investment_lots
                 WHERE owner_id = ? AND instrument_id = ? AND superseded_at IS NULL
                   AND origin <> 'SHORT_OPENING' AND acquisition_date <= ?
                 ORDER BY portfolio_id
                """, UUID.class, owner.getId(), request.instrumentId(), request.recordDate());
        if (portfolioIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No eligible fund units were found in the owner's portfolios on the record date");
        }
        if (!new HashSet<>(portfolioIds).containsAll(manualTaxes.keySet())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Manual tax entries may only reference portfolios with eligible fund units");
        }

        int portfoliosProcessed = 0;
        BigDecimal totalGross = BigDecimal.ZERO;
        for (UUID portfolioId : portfolioIds) {
            List<Map<String, Object>> linkedInvestorProfiles = jdbc.queryForList("""
                    SELECT i.id AS "investorId", i.nationality_country_code AS "nationalityCountryCode",
                           i.type AS "investorType", i.tax_residency_status AS "taxResidencyStatus",
                           i.tax_residence_country_code AS "taxResidenceCountryCode"
                      FROM public.portfolios p
                      JOIN public.investors i ON i.id = p.investor_id AND i.owner_id = p.owner_id
                     WHERE p.id = ? AND p.owner_id = ? AND p.investor_id IS NOT NULL
                    """, portfolioId, owner.getId());
            Map<String, Object> investorProfile = linkedInvestorProfiles.isEmpty()
                    ? Map.of() : linkedInvestorProfiles.getFirst();
            UUID linkedInvestorId = investorProfile.isEmpty() ? null : (UUID) investorProfile.get("investorId");
            InvestorTaxSettingsService.TaxSettings investorSettings = linkedInvestorId == null
                    ? new InvestorTaxSettingsService.TaxSettings(null, true, true, null, null, null, null)
                    : investorTaxSettingsService.effective(linkedInvestorId, owner.getId(), request.paymentDate());
            Map<String, Object> fundProfile = jdbc.queryForMap("""
                    SELECT fund_domicile AS "fundDomicile", fund_type AS "fundType"
                      FROM public.investment_instruments WHERE id = ?
                    """, request.instrumentId());
            String fundDomicile = (String) fundProfile.get("fundDomicile");
            if (!"ONSHORE".equals(fundDomicile) && !"OFFSHORE".equals(fundDomicile)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Classify the fund as onshore or offshore before recording taxable income");
            }
            ManualTaxInput manual = manualTaxes.get(portfolioId);
            String investorType = (String) investorProfile.get("investorType");
            String investorResidency = (String) investorProfile.get("taxResidencyStatus");
            String investorResidenceCountry = (String) investorProfile.get("taxResidenceCountryCode");
            boolean manualTaxReviewRequired = "OFFSHORE".equals(fundDomicile)
                    || investorProfile.isEmpty()
                    || !"INDIVIDUAL".equals(investorType)
                    || !"BRAZIL_RESIDENT".equals(investorResidency)
                    || !"BR".equals(investorResidenceCountry);
            if (manualTaxReviewRequired && pu.interest().signum() > 0
                    && (manual == null || (manual.actualIncomeTax() == null && manual.actualIof() == null))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This fund/investor combination requires manually confirmed actual IR/IOF and a reason; automatic Brazilian individual-resident rates are not assumed");
            }
            List<InvestmentLot> portfolioLots = lots.findAllActiveForReprocessing(portfolioId, request.instrumentId())
                    .stream()
                    .filter(lot -> lot.getOrigin() != InvestmentLotOrigin.SHORT_OPENING)
                    .filter(lot -> !lot.getAcquisitionDate().isAfter(request.recordDate()))
                    .toList();
            List<EligibleLot> eligibleLots = new ArrayList<>();
            BigDecimal eligibleQuantity = BigDecimal.ZERO;
            for (InvestmentLot lot : portfolioLots) {
                BigDecimal allocatedByRecordDate = allocatedQuantityThrough(lot.getId(), request.recordDate());
                BigDecimal eligible = lot.getQuantityOriginal().subtract(allocatedByRecordDate)
                        .setScale(SCALE, RoundingMode.HALF_UP);
                if (eligible.signum() <= 0) continue;
                if (pu.amortization().signum() > 0 && hasAllocationsAfter(lot.getId(), request.recordDate())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Fund amortization predates a later disposal in lot " + lot.getId()
                                    + "; transaction history must be reprocessed before applying principal reduction");
                }
                if (pu.amortization().signum() > 0
                        && eligible.compareTo(lot.getQuantityRemaining()) != 0) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Fund amortization requires the lot's current quantity to match its record-date eligible quantity");
                }
                eligibleLots.add(new EligibleLot(lot, eligible));
                eligibleQuantity = eligibleQuantity.add(eligible);
            }
            if (eligibleQuantity.signum() <= 0) continue;
            BigDecimal targetGross = eligibleQuantity.multiply(pu.total()).setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal targetInterest = eligibleQuantity.multiply(pu.interest()).setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal targetAmortization = targetGross.subtract(targetInterest).setScale(SCALE, RoundingMode.HALF_UP);
            List<LotCalculation> allocations = new ArrayList<>();
            BigDecimal interestAmount = BigDecimal.ZERO;
            BigDecimal amortizationAmount = BigDecimal.ZERO;
            BigDecimal calculatedIr = BigDecimal.ZERO;
            BigDecimal calculatedIof = BigDecimal.ZERO;
            BigDecimal comeCotasCreditTotal = BigDecimal.ZERO;
            for (int index = 0; index < eligibleLots.size(); index++) {
                EligibleLot eligibleLot = eligibleLots.get(index);
                InvestmentLot lot = eligibleLot.lot();
                BigDecimal lotInterest = index == eligibleLots.size() - 1
                        ? targetInterest.subtract(interestAmount)
                        : eligibleLot.quantity().multiply(pu.interest()).setScale(SCALE, RoundingMode.DOWN);
                BigDecimal lotAmortization = index == eligibleLots.size() - 1
                        ? targetAmortization.subtract(amortizationAmount)
                        : eligibleLot.quantity().multiply(pu.amortization()).setScale(SCALE, RoundingMode.DOWN);
                BigDecimal costBefore = lot.getRemainingCostBasis();
                BigDecimal costAfter = costBefore;
                if (lotAmortization.signum() > 0) {
                    try {
                        lot.applyCapitalAmortization(lotAmortization);
                        costAfter = lot.getRemainingCostBasis();
                        lots.saveAndFlush(lot);
                    } catch (IllegalArgumentException exception) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Fund principal amortization exceeds remaining cost basis for lot " + lot.getId(),
                                exception);
                    }
                }
                TaxAmounts tax = calculateTax(request.instrumentId(), request.paymentDate(),
                        lot.getAcquisitionDate(), lotInterest, owner.getId(), lot.getId(),
                        investorSettings.incomeTaxEnabled(), investorSettings.iofEnabled(),
                        manualTaxReviewRequired);
                allocations.add(new LotCalculation(lot, eligibleLot.quantity(), lotInterest, lotAmortization,
                        costBefore, costAfter, tax.holdingDays(), tax.ruleId(), tax.rate(),
                        tax.comeCotasCredit(), tax.incomeTax(), tax.iof()));
                interestAmount = interestAmount.add(lotInterest);
                amortizationAmount = amortizationAmount.add(lotAmortization);
                comeCotasCreditTotal = comeCotasCreditTotal.add(tax.comeCotasCredit());
                calculatedIr = calculatedIr.add(tax.incomeTax());
                calculatedIof = calculatedIof.add(tax.iof());
            }
            if (manual != null && (manual.reason() == null || manual.reason().isBlank())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Manual tax values require a reason for portfolio " + portfolioId);
            }
            if (manual != null && interestAmount.signum() == 0
                    && ((manual.actualIncomeTax() != null && manual.actualIncomeTax().signum() > 0)
                    || (manual.actualIof() != null && manual.actualIof().signum() > 0))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Tax cannot be entered for an event without an interest component");
            }
            if (manual != null && interestAmount.signum() > 0
                    && manual.actualIncomeTax() != null && manual.actualIof() != null
                    && manual.actualIncomeTax().add(manual.actualIof()).compareTo(interestAmount) > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Actual IR and IOF cannot exceed the event's interest amount");
            }
            UUID eventPortfolioId = UUID.randomUUID();
            BigDecimal gross = targetGross;
            jdbc.update("""
                    INSERT INTO public.fund_income_event_portfolios (
                        id, event_id, owner_id, portfolio_id, eligible_quantity, gross_amount,
                        interest_amount, amortization_amount, come_cotas_credit, calculated_income_tax, calculated_iof,
                        actual_income_tax, actual_iof, tax_source, tax_reason, tax_evidence_reference,
                        investor_tax_settings_id, investor_income_tax_enabled, investor_iof_enabled,
                        investor_nationality_country_code, investor_type, investor_tax_residency_status,
                        investor_tax_residence_country_code, fund_domicile, fund_type, fund_tax_profile_snapshot
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                    """, eventPortfolioId, eventId, owner.getId(), portfolioId, eligibleQuantity, gross,
                    interestAmount, amortizationAmount, comeCotasCreditTotal, calculatedIr, calculatedIof,
                    manual == null ? null : manual.actualIncomeTax(),
                    manual == null ? null : manual.actualIof(),
                    manualTaxReviewRequired && interestAmount.signum() > 0
                            ? ("OFFSHORE".equals(fundDomicile) ? "MANUAL_OFFSHORE_REVIEW" : "MANUAL_PROFILE_REVIEW")
                            : manual == null || (manual.actualIncomeTax() == null && manual.actualIof() == null)
                                    ? "CALCULATED" : "MANUAL_ACTUAL",
                    manual == null ? null : manual.reason(),
                    manual == null ? null : manual.evidenceReference(),
                    investorSettings.id(), investorSettings.incomeTaxEnabled(), investorSettings.iofEnabled(),
                    investorProfile.get("nationalityCountryCode"), investorProfile.get("investorType"),
                    investorProfile.get("taxResidencyStatus"), investorProfile.get("taxResidenceCountryCode"),
                    fundDomicile, fundProfile.get("fundType"),
                    "{\"fundDomicile\":" + jsonNullable(fundDomicile)
                            + ",\"fundType\":" + jsonNullable(fundProfile.get("fundType"))
                            + ",\"investorType\":" + jsonNullable(investorProfile.get("investorType"))
                            + ",\"nationalityCountryCode\":" + jsonNullable(investorProfile.get("nationalityCountryCode"))
                            + ",\"taxResidencyStatus\":" + jsonNullable(investorProfile.get("taxResidencyStatus"))
                            + ",\"taxResidenceCountryCode\":" + jsonNullable(investorProfile.get("taxResidenceCountryCode"))
                            + ",\"investorTaxSettingsId\":" + jsonNullable(investorSettings.id())
                            + ",\"incomeTaxEnabled\":" + investorSettings.incomeTaxEnabled()
                            + ",\"iofEnabled\":" + investorSettings.iofEnabled() + "}");

            BigDecimal manualIrRemaining = manual == null || manual.actualIncomeTax() == null
                    ? null : manual.actualIncomeTax();
            BigDecimal manualIofRemaining = manual == null || manual.actualIof() == null
                    ? null : manual.actualIof();
            int lastInterestIndex = -1;
            for (int i = 0; i < allocations.size(); i++) {
                if (allocations.get(i).interestAmount().signum() > 0) lastInterestIndex = i;
            }
            for (int index = 0; index < allocations.size(); index++) {
                LotCalculation allocation = allocations.get(index);
                BigDecimal actualIr = null;
                BigDecimal actualIof = null;
                if (manualIrRemaining != null) {
                    actualIr = interestAmount.signum() == 0 || allocation.interestAmount().signum() == 0
                            ? BigDecimal.ZERO
                            : index == lastInterestIndex ? manualIrRemaining
                            : manual.actualIncomeTax().multiply(allocation.interestAmount())
                                    .divide(interestAmount, SCALE, RoundingMode.DOWN);
                    manualIrRemaining = manualIrRemaining.subtract(actualIr);
                }
                if (manualIofRemaining != null) {
                    actualIof = interestAmount.signum() == 0 || allocation.interestAmount().signum() == 0
                            ? BigDecimal.ZERO
                            : index == lastInterestIndex ? manualIofRemaining
                            : manual.actualIof().multiply(allocation.interestAmount())
                                    .divide(interestAmount, SCALE, RoundingMode.HALF_UP);
                    manualIofRemaining = manualIofRemaining.subtract(actualIof);
                }
                jdbc.update("""
                        INSERT INTO public.fund_income_event_lot_allocations (
                            id, event_portfolio_id, investment_lot_id, eligible_quantity,
                            interest_amount, amortization_amount, come_cotas_credit, cost_basis_before, cost_basis_after,
                            holding_days, tax_rule_id, income_tax_rate, calculated_income_tax,
                            calculated_iof, actual_income_tax, actual_iof
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, UUID.randomUUID(), eventPortfolioId, allocation.lot().getId(),
                        allocation.quantity(), allocation.interestAmount(), allocation.amortizationAmount(),
                        allocation.comeCotasCredit(), allocation.costBasisBefore(), allocation.costBasisAfter(), allocation.holdingDays(),
                        allocation.taxRuleId(), allocation.incomeTaxRate(), allocation.calculatedIncomeTax(),
                        allocation.calculatedIof(), actualIr, actualIof);
            }

            String description = "Fund income event: " + request.nickname();
            String reason = "Generated from registered fund income event " + eventId;
            UUID interestEntryId = null;
            UUID amortizationEntryId = null;
            UUID taxEntryId = null;
            if (interestAmount.signum() > 0) {
                var entry = cashLedger.createEntry(portfolioId, owner.getId(),
                        new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.INTEREST,
                                request.paymentDate(), currency, interestAmount,
                                description + " - interest", reason, request.instrumentId(), null, null));
                interestEntryId = entry.id();
            }
            if (amortizationAmount.signum() > 0) {
                var entry = cashLedger.createEntry(portfolioId, owner.getId(),
                        new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.AMORTIZATION,
                                request.paymentDate(), currency, amortizationAmount,
                                description + " - principal amortization", reason, request.instrumentId(), null, null));
                amortizationEntryId = entry.id();
            }
            BigDecimal taxToPay = (manual == null || manual.actualIncomeTax() == null
                    ? calculatedIr : manual.actualIncomeTax())
                    .add(manual == null || manual.actualIof() == null ? calculatedIof : manual.actualIof());
            if (taxToPay.compareTo(interestAmount) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Combined IR and IOF cannot exceed the event's interest component");
            }
            if (taxToPay.signum() > 0) {
                var entry = cashLedger.createEntry(portfolioId, owner.getId(),
                        new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.TAX,
                                request.paymentDate(), currency, taxToPay,
                                description + " - IR/IOF", reason, request.instrumentId(), null, null));
                taxEntryId = entry.id();
            }
            jdbc.update("""
                    UPDATE public.fund_income_event_portfolios
                       SET interest_cash_entry_id = ?, amortization_cash_entry_id = ?, tax_cash_entry_id = ?
                     WHERE id = ?
                    """, interestEntryId, amortizationEntryId, taxEntryId, eventPortfolioId);
            jdbc.update("""
                    INSERT INTO public.fund_income_event_audit_history
                    (id, owner_id, event_id, action, actor_id, reason, after_state)
                    VALUES (?, ?, ?, 'PORTFOLIO_ALLOCATED', ?, ?, CAST(? AS jsonb))
                    """, UUID.randomUUID(), owner.getId(), eventId, owner.getId(), reason,
                    "{\"portfolioId\":\"" + portfolioId + "\",\"eligibleQuantity\":\"" + eligibleQuantity
                            + "\",\"grossAmount\":\"" + gross + "\"}");
            if (manual != null && (manual.actualIncomeTax() != null || manual.actualIof() != null)) {
                jdbc.update("""
                        INSERT INTO public.fund_income_event_audit_history
                        (id, owner_id, event_id, action, actor_id, reason, after_state)
                        VALUES (?, ?, ?, 'ACTUAL_TAX_RECORDED', ?, ?, CAST(? AS jsonb))
                        """, UUID.randomUUID(), owner.getId(), eventId, owner.getId(), manual.reason(),
                        "{\"portfolioId\":\"" + portfolioId + "\",\"actualIncomeTax\":\""
                                + manual.actualIncomeTax() + "\",\"actualIof\":\"" + manual.actualIof()
                                + "\",\"evidenceReference\":\"" + escapeJson(manual.evidenceReference()) + "\"}");
            }
            portfoliosProcessed++;
            totalGross = totalGross.add(gross);
        }
        if (portfoliosProcessed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No eligible fund units were found on the record date");
        }
        jdbc.update("""
                INSERT INTO public.fund_income_event_audit_history
                (id, owner_id, event_id, action, actor_id, reason, after_state)
                VALUES (?, ?, ?, 'CREATED', ?, ?, CAST(? AS jsonb))
                """, UUID.randomUUID(), owner.getId(), eventId, owner.getId(),
                "Fund income event created", "{\"portfoliosProcessed\":" + portfoliosProcessed
                        + ",\"grossAmount\":\"" + totalGross
                        + "\",\"interestPercent\":\"" + pu.interestPercent()
                        + "\",\"amortizationPercent\":\"" + pu.amortizationPercent()
                        + "\",\"interestPercentMode\":\"" + pu.interestPercentMode()
                        + "\",\"interestPercentRuleId\":\"" + pu.interestPercentRuleId() + "\"}");
        return detail(eventId, principal);
    }

    private void validateDates(CreateFundIncomeEventRequest request) {
        if (request.paymentDate().isBefore(request.recordDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment date cannot precede record date");
        }
        if (request.exDate() != null && request.exDate().isAfter(request.recordDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ex-date cannot follow the record date");
        }
        if (request.announcedDate() != null && request.announcedDate().isAfter(request.paymentDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Announcement date cannot follow payment date");
        }
    }

    PuBreakdown resolvePu(CreateFundIncomeEventRequest request) {
        BigDecimal total = request.totalPu().setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal interest = request.interestPu();
        BigDecimal amortization = request.amortizationPu();
        String percentMode = request.interestPercentMode() == null || request.interestPercentMode().isBlank()
                ? "MANUAL" : request.interestPercentMode().trim().toUpperCase(Locale.ROOT);
        if (!List.of("MANUAL", "FUND_RULE").contains(percentMode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported interest percentage source");
        }
        UUID percentRuleId = null;
        BigDecimal interestPercent = request.interestPercent();
        BigDecimal amortizationPercent = request.amortizationPercent();
        if (request.eventType() == FundIncomeEventType.INTEREST) {
            percentMode = "MANUAL";
            interestPercent = new BigDecimal("100");
            amortizationPercent = BigDecimal.ZERO;
        } else if ("FUND_RULE".equals(percentMode)) {
            List<Map<String, Object>> rules = jdbc.queryForList("""
                    SELECT id, value_numeric
                      FROM public.fund_rules
                     WHERE instrument_id = ? AND rule_code = 'income_interest_percent'
                       AND unit = 'PERCENTAGE' AND review_status = 'CONFIRMED'
                       AND effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                     ORDER BY effective_from DESC, updated_at DESC
                     LIMIT 1
                    """, request.instrumentId(), request.paymentDate(), request.paymentDate());
            if (rules.isEmpty() || rules.getFirst().get("value_numeric") == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "No confirmed income_interest_percent fund rule is effective on the payment date");
            }
            percentRuleId = (UUID) rules.getFirst().get("id");
            interestPercent = (BigDecimal) rules.getFirst().get("value_numeric");
            amortizationPercent = new BigDecimal("100").subtract(interestPercent);
            interest = null;
            amortization = null;
        } else if (interestPercent == null && amortizationPercent == null
                && interest == null && amortization == null) {
            interestPercent = new BigDecimal("15");
            amortizationPercent = new BigDecimal("85");
        }
        if (interestPercent != null || amortizationPercent != null) {
            if (interestPercent == null || amortizationPercent == null
                    || interestPercent.signum() < 0 || amortizationPercent.signum() < 0
                    || interestPercent.add(amortizationPercent).compareTo(new BigDecimal("100")) != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Interest and amortization percentages must both be supplied and total 100%");
            }
            BigDecimal fromPercentInterest = total.multiply(interestPercent)
                    .divide(new BigDecimal("100"), SCALE, RoundingMode.HALF_UP);
            BigDecimal fromPercentAmortization = total.subtract(fromPercentInterest);
            if (interest != null && interest.setScale(SCALE, RoundingMode.HALF_UP).compareTo(fromPercentInterest) != 0
                    || amortization != null && amortization.setScale(SCALE, RoundingMode.HALF_UP)
                            .compareTo(fromPercentAmortization) != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "PU components do not match the supplied percentages");
            }
            interest = fromPercentInterest;
            amortization = fromPercentAmortization;
        } else if (interest == null && amortization == null) {
            if (request.eventType() == FundIncomeEventType.INTEREST) {
                interest = total;
                amortization = BigDecimal.ZERO;
            } else if (request.eventType() == FundIncomeEventType.AMORTIZATION) {
                interest = BigDecimal.ZERO;
                amortization = total;
            } else throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A distribution event requires interest/amortization PU or percentages");
        } else if (interest == null) {
            interest = total.subtract(amortization);
        } else if (amortization == null) {
            amortization = total.subtract(interest);
        }
        interest = interest.setScale(SCALE, RoundingMode.HALF_UP);
        amortization = amortization.setScale(SCALE, RoundingMode.HALF_UP);
        if (interest.signum() < 0 || amortization.signum() < 0
                || interest.add(amortization).compareTo(total) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Total PU must equal interest PU plus amortization PU");
        }
        if (request.eventType() == FundIncomeEventType.INTEREST && amortization.signum() != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "PU components do not match the selected event type");
        }
        if (interestPercent == null && total.signum() > 0) {
            interestPercent = interest.multiply(new BigDecimal("100"))
                    .divide(total, 6, RoundingMode.HALF_UP);
            amortizationPercent = new BigDecimal("100").subtract(interestPercent);
        }
        if (interestPercent == null || amortizationPercent == null
                || interestPercent.signum() < 0 || interestPercent.compareTo(new BigDecimal("100")) > 0
                || amortizationPercent.signum() < 0 || amortizationPercent.compareTo(new BigDecimal("100")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Interest percentage must be between 0 and 100");
        }
        return new PuBreakdown(total, interest, amortization, interestPercent, amortizationPercent,
                percentMode, percentRuleId);
    }

    private String requireFund(UUID instrumentId) {
        List<String> currencies = jdbc.queryForList("""
                SELECT currency FROM public.investment_instruments
                 WHERE id = ? AND asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND')
                """, String.class, instrumentId);
        if (currencies.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fund instrument not found");
        }
        return currencies.getFirst();
    }

    private String normalizeCurrency(String value) {
        String currency = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        try {
            return Currency.getInstance(currency).getCurrencyCode();
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unsupported ISO 4217 currency: " + currency, exception);
        }
    }

    private BigDecimal allocatedQuantityThrough(UUID lotId, LocalDate date) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(a.quantity), 0)
                  FROM public.investment_lot_allocations a
                  JOIN public.investment_transactions t ON t.id = a.investment_transaction_id
                 WHERE a.investment_lot_id = ? AND t.trade_date <= ?
                """, BigDecimal.class, lotId, date);
    }

    private boolean hasAllocationsAfter(UUID lotId, LocalDate date) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM public.investment_lot_allocations a
                    JOIN public.investment_transactions t ON t.id = a.investment_transaction_id
                    WHERE a.investment_lot_id = ? AND t.trade_date > ?
                )
                """, Boolean.class, lotId, date);
        return Boolean.TRUE.equals(exists);
    }

    TaxAmounts calculateTax(UUID instrumentId, LocalDate paymentDate, LocalDate acquisitionDate,
            BigDecimal interestAmount, UUID ownerId, UUID lotId,
            boolean investorIncomeTaxEnabled, boolean investorIofEnabled, boolean manualReviewRequired) {
        long holdingDays = ChronoUnit.DAYS.between(acquisitionDate, paymentDate);
        if (manualReviewRequired) {
            // Offshore funds, institutional investors and non-residents need a specific tax
            // determination; do not apply Brazilian individual-resident brackets by default.
            return new TaxAmounts(holdingDays, null, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO);
        }
        List<Map<String, Object>> rules = jdbc.queryForList("""
                SELECT id, income_tax_rate, come_cotas_enabled, iof_enabled, tax_regime
                  FROM public.fund_tax_rules
                 WHERE instrument_id = ? AND review_status = 'CONFIRMED'
                   AND effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                 ORDER BY version_number DESC LIMIT 1
                """, instrumentId, paymentDate, paymentDate);
        if (interestAmount.signum() == 0 || (!investorIncomeTaxEnabled && !investorIofEnabled)) {
            return new TaxAmounts(holdingDays, rules.isEmpty() ? null : (UUID) rules.getFirst().get("id"),
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        if (rules.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A confirmed fund tax rule is required to calculate tax on the interest component");
        }
        Map<String, Object> rule = rules.getFirst();
        String regime = (String) rule.get("tax_regime");
        BigDecimal fallbackRate = (BigDecimal) rule.get("income_tax_rate");
        BigDecimal rate = investorIncomeTaxEnabled
                ? resolveTaxRate(regime, holdingDays, fallbackRate, paymentDate)
                : BigDecimal.ZERO;
        if (investorIncomeTaxEnabled && rate == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No confirmed income-tax bracket applies to a fund lot's holding period");
        }
        BigDecimal iof = investorIofEnabled && Boolean.TRUE.equals(rule.get("iof_enabled"))
                ? BrazilianInvestmentTaxRates.calculateIof(interestAmount, holdingDays)
                : BigDecimal.ZERO;
        BigDecimal grossIr = interestAmount.subtract(iof).max(BigDecimal.ZERO)
                .multiply(rate).setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal comeCotasCredit = investorIncomeTaxEnabled && Boolean.TRUE.equals(rule.get("come_cotas_enabled"))
                ? jdbc.queryForObject("""
                    SELECT COALESCE(SUM(amount), 0)
                      FROM public.investment_lot_tax_adjustments
                     WHERE owner_id = ? AND investment_lot_id = ?
                       AND adjustment_type = 'COME_COTAS_CREDIT' AND adjustment_date <= ?
                    """, BigDecimal.class, ownerId, lotId, paymentDate)
                : BigDecimal.ZERO;
        BigDecimal dueIr = investorIncomeTaxEnabled
                ? grossIr.subtract(comeCotasCredit).max(BigDecimal.ZERO).setScale(SCALE, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        return new TaxAmounts(holdingDays, (UUID) rule.get("id"),
                investorIncomeTaxEnabled ? rate : BigDecimal.ZERO,
                comeCotasCredit, dueIr, iof);
    }

    private BigDecimal resolveTaxRate(String regime, long holdingDays, BigDecimal fallbackRate, LocalDate date) {
        if ("EXEMPT".equals(regime)) return BigDecimal.ZERO;
        if ("FIXED".equals(regime) || "CUSTOM".equals(regime)) return fallbackRate;
        String bracketRegime = "SHORT_TERM".equals(regime) ? "SHORT_TERM" : "LONG_TERM";
        List<BigDecimal> rates = jdbc.queryForList("""
                SELECT income_tax_rate FROM public.fund_tax_rate_brackets
                 WHERE tax_regime = ? AND min_holding_days <= ?
                   AND (max_holding_days IS NULL OR max_holding_days >= ?)
                   AND effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                   AND review_status = 'CONFIRMED'
                 ORDER BY effective_from DESC LIMIT 1
                """, BigDecimal.class, bracketRegime, holdingDays, holdingDays, date, date);
        if (rates.isEmpty() && "REGRESSIVE".equals(regime)) {
            return resolveTaxRate("LONG_TERM", holdingDays, fallbackRate, date);
        }
        return rates.isEmpty() ? null : rates.getFirst();
    }

    private void validateManualTaxes(List<ManualTaxInput> values) {
        if (values == null) return;
        Set<UUID> ids = new HashSet<>();
        for (ManualTaxInput value : values) {
            if (!ids.add(value.portfolioId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate manual tax portfolio");
            }
            if (value.actualIncomeTax() != null && value.actualIncomeTax().signum() < 0
                    || value.actualIof() != null && value.actualIof().signum() < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Actual tax values cannot be negative");
            }
            if ((value.actualIncomeTax() != null || value.actualIof() != null)
                    && (value.reason() == null || value.reason().isBlank())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Manual actual tax requires a reason");
            }
        }
    }

    private String fingerprint(CreateFundIncomeEventRequest request, PuBreakdown pu, String currency) {
        String manualTaxFingerprint = request.manualTaxes() == null ? "" : request.manualTaxes().stream()
                .sorted(java.util.Comparator.comparing(value -> value.portfolioId().toString()))
                .map(value -> value.portfolioId() + ":" + value.actualIncomeTax() + ":"
                        + value.actualIof() + ":" + value.reason() + ":" + value.evidenceReference())
                .collect(java.util.stream.Collectors.joining(";"));
        String raw = String.join("|", request.instrumentId().toString(), request.eventType().name(),
                request.nickname().trim(), String.valueOf(request.announcedDate()), request.recordDate().toString(),
                String.valueOf(request.exDate()), request.paymentDate().toString(), pu.total().toPlainString(),
                pu.interest().toPlainString(), pu.amortization().toPlainString(),
                pu.interestPercent().toPlainString(), pu.amortizationPercent().toPlainString(),
                pu.interestPercentMode(), String.valueOf(pu.interestPercentRuleId()), currency,
                manualTaxFingerprint);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String jsonNullable(Object value) {
        return value == null ? "null" : "\"" + escapeJson(value.toString()) + "\"";
    }

    private String escapeJson(String value) {
        return value == null ? "" : value.replace("\\", "\\").replace("\"", "\"")
                .replace("\n", " ").replace("\r", " ");
    }

    public enum FundIncomeEventType { INTEREST, AMORTIZATION, DISTRIBUTION }

    public record ManualTaxInput(@NotNull UUID portfolioId,
            @DecimalMin("0.00") BigDecimal actualIncomeTax,
            @DecimalMin("0.00") BigDecimal actualIof,
            @Size(max = 1000) String reason,
            @Size(max = 1500) String evidenceReference) {}

    public record CreateFundIncomeEventRequest(
            @NotNull UUID instrumentId,
            @NotNull FundIncomeEventType eventType,
            @NotBlank @Size(max = 200) String nickname,
            LocalDate announcedDate,
            @NotNull LocalDate recordDate,
            LocalDate exDate,
            @NotNull LocalDate paymentDate,
            @NotBlank @Size(min = 3, max = 3) String currency,
            @NotNull @DecimalMin("0.00000001") BigDecimal totalPu,
            @DecimalMin("0.00000000") BigDecimal interestPu,
            @DecimalMin("0.00000000") BigDecimal amortizationPu,
            @DecimalMin("0.000000") BigDecimal interestPercent,
            @DecimalMin("0.000000") BigDecimal amortizationPercent,
            String interestPercentMode,
            List<@Valid ManualTaxInput> manualTaxes) {
        public CreateFundIncomeEventRequest(UUID instrumentId, FundIncomeEventType eventType,
                String nickname, LocalDate announcedDate, LocalDate recordDate, LocalDate exDate,
                LocalDate paymentDate, String currency, BigDecimal totalPu, BigDecimal interestPu,
                BigDecimal amortizationPu, BigDecimal interestPercent, BigDecimal amortizationPercent,
                List<ManualTaxInput> manualTaxes) {
            this(instrumentId, eventType, nickname, announcedDate, recordDate, exDate, paymentDate,
                    currency, totalPu, interestPu, amortizationPu, interestPercent, amortizationPercent,
                    "MANUAL", manualTaxes);
        }
    }

    private record EligibleLot(InvestmentLot lot, BigDecimal quantity) {}
    record PuBreakdown(BigDecimal total, BigDecimal interest, BigDecimal amortization,
            BigDecimal interestPercent, BigDecimal amortizationPercent,
            String interestPercentMode, UUID interestPercentRuleId) {}
    private record TaxAmounts(long holdingDays, UUID ruleId, BigDecimal rate,
            BigDecimal comeCotasCredit, BigDecimal incomeTax, BigDecimal iof) {}
    private record LotCalculation(InvestmentLot lot, BigDecimal quantity,
            BigDecimal interestAmount, BigDecimal amortizationAmount,
            BigDecimal costBasisBefore, BigDecimal costBasisAfter, long holdingDays,
            UUID taxRuleId, BigDecimal incomeTaxRate, BigDecimal comeCotasCredit,
            BigDecimal calculatedIncomeTax, BigDecimal calculatedIof) {}
}
