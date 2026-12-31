package com.bracco.ledgerflow.fund;

import com.bracco.ledgerflow.investment.InvestmentTransactionService;
import com.bracco.ledgerflow.investor.InvestorTaxSettingsService;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.LotAccountingService;
import com.bracco.ledgerflow.investment.LotAllocationMethod;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Owner-scoped fund tax rules, come-cotas events, lot snapshots and redemption tax previews. */
@RestController
@RequestMapping("/api/fund-tax")
public class FundTaxController {
    private final JdbcTemplate jdbc;
    private final CurrentUserService users;
    private final InvestmentTransactionService transactions;
    private final InvestorTaxSettingsService investorTaxSettingsService;

    @org.springframework.beans.factory.annotation.Autowired
    public FundTaxController(JdbcTemplate jdbc, CurrentUserService users,
            InvestmentTransactionService transactions, InvestorTaxSettingsService investorTaxSettingsService) {
        this.jdbc = jdbc;
        this.users = users;
        this.transactions = transactions;
        this.investorTaxSettingsService = investorTaxSettingsService;
    }

    public FundTaxController(JdbcTemplate jdbc, CurrentUserService users,
            InvestmentTransactionService transactions) {
        this(jdbc, users, transactions, null);
    }

    @GetMapping("/rate-brackets")
    public List<Map<String, Object>> rateBrackets() {
        return jdbc.queryForList("""
                SELECT tax_regime AS "taxRegime", min_holding_days AS "minHoldingDays",
                       max_holding_days AS "maxHoldingDays", income_tax_rate AS "incomeTaxRate"
                  FROM fund_tax_rate_brackets
                 WHERE effective_from <= CURRENT_DATE
                   AND (effective_to IS NULL OR effective_to >= CURRENT_DATE)
                   AND review_status = 'CONFIRMED'
                 ORDER BY tax_regime, min_holding_days
                """);
    }

    @GetMapping("/instruments/{instrumentId}/rules")
    public List<Map<String, Object>> rules(@PathVariable UUID instrumentId) {
        requireFund(instrumentId);
        return jdbc.queryForList("""
                SELECT r.id, r.instrument_id AS "instrumentId", r.version_number AS version,
                       r.effective_from AS "effectiveFrom",
                       COALESCE(r.effective_to, (
                           SELECT MIN(next_rule.effective_from - 1) FROM fund_tax_rules next_rule
                            WHERE next_rule.instrument_id = r.instrument_id
                              AND next_rule.version_number > r.version_number
                              AND next_rule.effective_from > r.effective_from)) AS "effectiveTo",
                       come_cotas_enabled AS "comeCotasEnabled", iof_enabled AS "iofEnabled", come_cotas_rate AS "comeCotasRate",
                       come_cotas_months AS "comeCotasMonths", income_tax_rate AS "incomeTaxRate",
                       tax_regime AS "taxRegime", source_type AS "sourceType",
                       source_reference AS "sourceReference", evidence_text AS "evidenceText",
                       review_status AS "reviewStatus", created_at AS "createdAt"
                  FROM fund_tax_rules r WHERE r.instrument_id = ?
                 ORDER BY r.version_number DESC
                """, instrumentId);
    }

    @PostMapping("/instruments/{instrumentId}/rules")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createRule(@PathVariable UUID instrumentId,
            @Valid @RequestBody TaxRuleRequest request,
            @AuthenticationPrincipal Object principal) {
        User actor = users.getAuthenticatedUser(principal);
        requireFund(instrumentId);
        if (request.effectiveTo() != null && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tax rule end date precedes start date");
        }
        validateRate(request.incomeTaxRate(), "Income tax rate");
        validateRate(request.comeCotasRate(), "Come-cotas rate");
        if (request.comeCotasEnabled() && (request.comeCotasRate() == null
                || request.comeCotasMonths() == null || request.comeCotasMonths().isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Enabled come-cotas requires a rate and at least one calendar month");
        }
        if (request.comeCotasMonths() != null && request.comeCotasMonths().stream()
                .anyMatch(month -> month == null || month < 1 || month > 12)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Come-cotas months must be between 1 and 12");
        }
        // Versions may overlap in calendar coverage; the highest applicable version wins for each date.
        int version = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version_number), 0) + 1 FROM fund_tax_rules WHERE instrument_id = ?",
                Integer.class, instrumentId);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO fund_tax_rules
                (id, instrument_id, version_number, effective_from, effective_to, come_cotas_enabled, iof_enabled,
                 come_cotas_rate, come_cotas_months, income_tax_rate, tax_regime, source_type,
                 source_reference, evidence_text, review_status, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS integer[]), ?, ?, ?, ?, ?, ?, ?)
                """, id, instrumentId, version, request.effectiveFrom(), request.effectiveTo(),
                request.comeCotasEnabled(), request.iofEnabled(), request.comeCotasRate(),
                request.comeCotasMonths() == null ? "{5,11}" : "{" + request.comeCotasMonths().stream()
                        .map(String::valueOf).collect(java.util.stream.Collectors.joining(",")) + "}",
                request.incomeTaxRate(), request.taxRegime() == null ? "REGRESSIVE" : request.taxRegime(),
                request.sourceType() == null ? "MANUAL" : request.sourceType(),
                request.sourceReference(), request.evidenceText(),
                request.reviewStatus() == null ? "PENDING_REVIEW" : request.reviewStatus(), actor.getId());
        audit(actor.getId(), "TAX_RULE", id, "VERSION_CREATED", request.evidenceText());
        return jdbc.queryForMap("SELECT * FROM fund_tax_rules WHERE id = ?", id);
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events(@AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        return jdbc.queryForList("""
                SELECT e.id, e.event_date AS "eventDate", e.event_type AS "eventType",
                       e.description, e.justification, e.evidence_reference AS "evidenceReference",
                       e.created_at AS "createdAt",
                       COALESCE(array_agg(i.instrument_id) FILTER (WHERE i.instrument_id IS NOT NULL),
                                ARRAY[]::uuid[]) AS "instrumentIds"
                  FROM fund_tax_events e
                  LEFT JOIN fund_tax_event_instruments i ON i.event_id = e.id
                 WHERE e.owner_id = ? GROUP BY e.id ORDER BY e.event_date DESC, e.created_at DESC
                """, owner.getId());
    }

    @PostMapping("/events")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createEvent(@Valid @RequestBody SpecialEventRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        if (request.instrumentIds().stream().distinct().count() != request.instrumentIds().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate fund selection");
        }
        for (UUID id : request.instrumentIds()) requireFund(id);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO fund_tax_events
                (id, owner_id, event_date, event_type, description, justification, evidence_reference)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, owner.getId(), request.eventDate(),
                request.eventType() == null ? "SPECIAL_COME_COTAS" : request.eventType(),
                request.description(), request.justification(), request.evidenceReference());
        for (UUID instrumentId : request.instrumentIds()) {
            jdbc.update("INSERT INTO fund_tax_event_instruments (event_id, instrument_id) VALUES (?, ?)",
                    id, instrumentId);
        }
        audit(owner.getId(), "SPECIAL_EVENT", id, "CREATED",
                "Selected funds: " + request.instrumentIds().size());
        return Map.of("id", id, "eventDate", request.eventDate(),
                "eventType", request.eventType() == null ? "SPECIAL_COME_COTAS" : request.eventType(),
                "description", request.description(), "instrumentIds", request.instrumentIds());
    }

    @PostMapping("/snapshots")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createSnapshot(@Valid @RequestBody SnapshotRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        Map<String, Object> lot = ownedLot(request.lotId(), owner.getId());
        BigDecimal quantity = (BigDecimal) lot.get("quantity_remaining");
        if (quantity.signum() <= 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Lot has no remaining quantity");
        UUID ruleId = activeRuleId((UUID) lot.get("instrument_id"), request.snapshotDate());
        BigDecimal marketValue = quantity.multiply(request.unitPrice()).setScale(8, RoundingMode.HALF_UP);
        BigDecimal cost = (BigDecimal) lot.get("remaining_cost_basis");
        BigDecimal gain = marketValue.subtract(cost).max(BigDecimal.ZERO);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO investment_lot_tax_snapshots
                (id, owner_id, portfolio_id, instrument_id, investment_lot_id, snapshot_date,
                 lot_quantity, unit_price, gross_market_value, acquisition_cost_basis, taxable_gain_basis,
                 income_tax_rate, come_cotas_rate, come_cotas_advance, tax_rule_id, provenance, calculation_memory)
                SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, r.income_tax_rate, r.come_cotas_rate,
                       ?, r.id, 'MANUAL_BASELINE', CAST(? AS jsonb)
                  FROM (SELECT 1) seed LEFT JOIN fund_tax_rules r ON r.id = ?
                """, id, owner.getId(), lot.get("portfolio_id"), lot.get("instrument_id"), request.lotId(),
                request.snapshotDate(), quantity, request.unitPrice(), marketValue, cost, gain,
                request.comeCotasAdvance() == null ? BigDecimal.ZERO : request.comeCotasAdvance(),
                "{\"source\":\"user-entered baseline\",\"reason\":\"" + escapeJson(request.reason()) + "\"}",
                ruleId);
        audit(owner.getId(), "LOT_TAX_SNAPSHOT", id, "BASELINE_RECORDED", request.reason());
        return Map.of("id", id, "lotId", request.lotId(), "snapshotDate", request.snapshotDate(),
                "quantity", quantity, "marketValue", marketValue, "costBasis", cost,
                "taxableGain", gain, "provenance", "MANUAL_BASELINE");
    }


    @GetMapping("/lots")
    public List<Map<String, Object>> openLots(@RequestParam UUID portfolioId,
            @RequestParam UUID instrumentId, @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        requireOwnedPortfolio(portfolioId, owner.getId());
        requireFund(instrumentId);
        return jdbc.queryForList("""
                SELECT id, acquisition_date AS "acquisitionDate",
                       quantity_remaining AS "quantityRemaining",
                       remaining_cost_basis AS "remainingCostBasis"
                  FROM investment_lots
                 WHERE owner_id = ? AND portfolio_id = ? AND instrument_id = ?
                   AND superseded_at IS NULL AND quantity_remaining > 0 AND origin <> 'SHORT_OPENING'
                 ORDER BY acquisition_date, created_at, id
                """, owner.getId(), portfolioId, instrumentId);
    }

    @PostMapping("/redemption-preview")
    @Transactional
    public Map<String, Object> preview(@Valid @RequestBody RedemptionPreviewRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        requireOwnedPortfolio(request.portfolioId(), owner.getId());
        requireFund(request.instrumentId());
        requireOnshoreFundForAutomaticBrazilianTax(request.instrumentId(), request.portfolioId(), owner.getId());
        InvestorTaxSettingsService.TaxSettings investorSettings = effectiveInvestorSettings(
                request.portfolioId(), owner.getId(), request.previewDate());
        boolean investorIncomeTaxEnabled = investorSettings.incomeTaxEnabled();
        boolean investorIofEnabled = investorSettings.iofEnabled();
        Map<String, Object> rule = activeRule(request.instrumentId(), request.previewDate());
        BigDecimal fallbackRate = rule == null ? null : (BigDecimal) rule.get("income_tax_rate");
        String taxRegime = rule == null ? null : (String) rule.get("tax_regime");
        List<Map<String, Object>> lots = jdbc.queryForList("""
                SELECT id, acquisition_date, quantity_remaining, remaining_cost_basis
                  FROM investment_lots
                 WHERE owner_id = ? AND portfolio_id = ? AND instrument_id = ?
                   AND superseded_at IS NULL AND quantity_remaining > 0
                   AND origin <> 'SHORT_OPENING' AND acquisition_date <= ?
                """, owner.getId(), request.portfolioId(), request.instrumentId(), request.previewDate());
        if (lots.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No open investment lots");
        Comparator<Map<String, Object>> byDate = Comparator
                .comparing((Map<String, Object> lot) -> (LocalDate) lot.get("acquisition_date"))
                .thenComparing(lot -> lot.get("id").toString());
        if ("LIFO".equals(request.strategy())) byDate = byDate.reversed();
        if ("LOWEST_TAX".equals(request.strategy())) {
            for (Map<String, Object> lot : lots) {
                long holdingDays = java.time.temporal.ChronoUnit.DAYS.between(
                        (LocalDate) lot.get("acquisition_date"), request.previewDate());
                BigDecimal lotRate = investorIncomeTaxEnabled
                        ? resolveIncomeTaxRate(taxRegime, holdingDays, fallbackRate, request.previewDate())
                        : BigDecimal.ZERO;
                if (investorIncomeTaxEnabled && lotRate == null) throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Lowest-tax strategy requires a confirmed rate bracket for every selected lot");
                BigDecimal unitCost = ((BigDecimal) lot.get("remaining_cost_basis"))
                        .divide((BigDecimal) lot.get("quantity_remaining"), 8, RoundingMode.HALF_UP);
                BigDecimal unitGain = request.unitPrice().subtract(unitCost).max(BigDecimal.ZERO);
                boolean iofEnabled = investorIofEnabled && rule != null && Boolean.TRUE.equals(rule.get("iof_enabled"));
                BigDecimal unitIof = iofEnabled
                        ? com.bracco.ledgerflow.investment.BrazilianInvestmentTaxRates.calculateIof(unitGain, holdingDays)
                        : BigDecimal.ZERO;
                lot.put("estimated_tax_per_unit",
                        unitIof.add(investorIncomeTaxEnabled
                                ? unitGain.subtract(unitIof).max(BigDecimal.ZERO).multiply(lotRate)
                                : BigDecimal.ZERO));
            }
            byDate = Comparator.comparing((Map<String, Object> lot) ->
                    (BigDecimal) lot.get("estimated_tax_per_unit"))
                    .thenComparing(lot -> (LocalDate) lot.get("acquisition_date"));
        }
        if ("MANUAL".equals(request.strategy())) {
            if (request.manualAllocations() == null || request.manualAllocations().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Manual strategy requires lot allocations");
            }
            if (request.manualAllocations().stream().map(ManualAllocation::lotId).distinct().count()
                    != request.manualAllocations().size()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each lot may appear only once in manual allocations");
            }
            lots.sort(Comparator.comparing(lot -> lot.get("id").toString()));
        } else {
            lots.sort(byDate);
        }

        BigDecimal remaining = request.quantity();
        BigDecimal costTotal = BigDecimal.ZERO;
        BigDecimal allocatedQuantity = BigDecimal.ZERO;
        List<Map<String, Object>> allocations = new ArrayList<>();
        for (Map<String, Object> lot : lots) {
            if (remaining.signum() <= 0) break;
            BigDecimal available = (BigDecimal) lot.get("quantity_remaining");
            BigDecimal selected;
            if ("MANUAL".equals(request.strategy())) {
                selected = request.manualAllocations().stream()
                        .filter(a -> a.lotId().equals(lot.get("id")))
                        .map(ManualAllocation::quantity).findFirst().orElse(BigDecimal.ZERO);
            } else {
                selected = remaining.min(available);
            }
            if (selected.signum() <= 0) continue;
            if (selected.compareTo(available) > 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Manual allocation exceeds the available lot quantity");
            BigDecimal cost = selected.compareTo(available) == 0
                    ? (BigDecimal) lot.get("remaining_cost_basis")
                    : ((BigDecimal) lot.get("remaining_cost_basis")).multiply(selected)
                        .divide(available, 8, RoundingMode.HALF_UP);
            BigDecimal gross = selected.multiply(request.unitPrice()).setScale(8, RoundingMode.HALF_UP);
            BigDecimal gain = gross.subtract(cost).max(BigDecimal.ZERO);
            long holdingDays = java.time.temporal.ChronoUnit.DAYS.between(
                    (LocalDate) lot.get("acquisition_date"), request.previewDate());
            BigDecimal lotRate = investorIncomeTaxEnabled
                    ? resolveIncomeTaxRate(taxRegime, holdingDays, fallbackRate, request.previewDate())
                    : BigDecimal.ZERO;
            boolean iofEnabled = investorIofEnabled && rule != null && Boolean.TRUE.equals(rule.get("iof_enabled"));
            BigDecimal iof = iofEnabled
                    ? com.bracco.ledgerflow.investment.BrazilianInvestmentTaxRates.calculateIof(gain, holdingDays)
                    : BigDecimal.ZERO.setScale(8);
            BigDecimal irBase = gain.subtract(iof).max(BigDecimal.ZERO);
            BigDecimal tax = !investorIncomeTaxEnabled || lotRate == null ? BigDecimal.ZERO
                    : irBase.multiply(lotRate).setScale(8, RoundingMode.HALF_UP);
            allocations.add(Map.ofEntries(
                    Map.entry("lotId", lot.get("id")),
                    Map.entry("acquisitionDate", lot.get("acquisition_date")),
                    Map.entry("holdingDays", holdingDays),
                    Map.entry("incomeTaxRate", lotRate == null ? BigDecimal.ZERO : lotRate),
                    Map.entry("taxRateAvailable", lotRate != null),
                    Map.entry("quantity", selected),
                    Map.entry("allocatedCostBasis", cost),
                    Map.entry("grossAmount", gross),
                    Map.entry("taxableGain", gain),
                    Map.entry("estimatedIof", iof),
                    Map.entry("estimatedTax", tax),
                    Map.entry("investorTaxSettingsId", investorSettings.id() == null ? "" : investorSettings.id().toString()),
                    Map.entry("investorIncomeTaxEnabled", investorIncomeTaxEnabled),
                    Map.entry("investorIofEnabled", investorIofEnabled)));
            remaining = remaining.subtract(selected);
            allocatedQuantity = allocatedQuantity.add(selected);
            costTotal = costTotal.add(cost);
        }
        if (remaining.signum() > 0) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Insufficient open quantity for this redemption preview");
        if ("MANUAL".equals(request.strategy()) && request.manualAllocations().stream()
                .map(ManualAllocation::quantity).reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(request.quantity()) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Manual allocations must sum exactly to requested quantity");
        }
        BigDecimal gross = request.quantity().multiply(request.unitPrice()).setScale(8, RoundingMode.HALF_UP);
        BigDecimal gain = gross.subtract(costTotal).max(BigDecimal.ZERO);
        boolean taxEstimateAvailable = (rule != null || (!investorIncomeTaxEnabled && !investorIofEnabled))
                && allocations.stream().allMatch(a -> Boolean.TRUE.equals(a.get("taxRateAvailable")));
        BigDecimal tax = allocations.stream().map(a -> (BigDecimal) a.get("estimatedTax"))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal estimatedIof = allocations.stream().map(a -> (BigDecimal) a.get("estimatedIof"))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String displayedRate = allocations.stream().map(a -> a.get("incomeTaxRate").toString()).distinct().count() == 1
                ? allocations.getFirst().get("incomeTaxRate").toString() : "BY_HOLDING_PERIOD";
        BigDecimal credit = investorIncomeTaxEnabled ? jdbc.queryForObject("""
                SELECT COALESCE(SUM(latest.come_cotas_advance), 0)
                  FROM investment_lot_tax_snapshots latest
                 WHERE latest.owner_id = ? AND latest.snapshot_date = (
                     SELECT MAX(s.snapshot_date) FROM investment_lot_tax_snapshots s
                      WHERE s.owner_id = latest.owner_id AND s.investment_lot_id = latest.investment_lot_id
                        AND s.snapshot_date <= ?)
                   AND latest.investment_lot_id IN (SELECT (value->>'lotId')::uuid
                       FROM jsonb_array_elements(CAST(? AS jsonb)) value)
                """, BigDecimal.class, owner.getId(), request.previewDate(),
                allocationsJson(allocations)) : BigDecimal.ZERO;
        if (credit == null) credit = BigDecimal.ZERO;
        BigDecimal due = estimatedIof.add(tax.subtract(credit).max(BigDecimal.ZERO));
        UUID previewId = UUID.randomUUID();
        UUID ruleId = rule == null ? null : (UUID) rule.get("id");
        jdbc.update("""
                INSERT INTO fund_redemption_tax_previews
                (id, owner_id, portfolio_id, instrument_id, preview_date, requested_quantity, unit_price,
                 allocation_strategy, gross_amount, allocated_cost_basis, taxable_gain, estimated_income_tax, estimated_iof,
                 come_cotas_credit, estimated_tax_due, tax_rule_id, allocation_details)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))
                """, previewId, owner.getId(), request.portfolioId(), request.instrumentId(), request.previewDate(),
                request.quantity(), request.unitPrice(), request.strategy(), gross, costTotal, gain, tax, estimatedIof,
                credit, due, ruleId, allocationsJson(allocations));
        for (Map<String, Object> allocation : allocations) {
            UUID lotId = (UUID) allocation.get("lotId");
            jdbc.update("""
                    INSERT INTO investment_lot_tax_snapshots
                    (id, owner_id, portfolio_id, instrument_id, investment_lot_id, snapshot_date,
                     lot_quantity, unit_price, gross_market_value, acquisition_cost_basis, taxable_gain_basis,
                     income_tax_rate, come_cotas_rate, come_cotas_advance, tax_rule_id, provenance, calculation_memory)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, 'CALCULATED', CAST(? AS jsonb))
                    """, UUID.randomUUID(), owner.getId(), request.portfolioId(), request.instrumentId(), lotId,
                    request.previewDate(), allocation.get("quantity"), request.unitPrice(),
                    allocation.get("grossAmount"), allocation.get("allocatedCostBasis"), allocation.get("taxableGain"),
                    allocation.get("incomeTaxRate"), rule == null ? null : rule.get("come_cotas_rate"), ruleId,
                    "{\"previewId\":\"" + previewId + "\"}");
        }
        for (Map<String, Object> allocation : allocations) {
            jdbc.update("""
                    INSERT INTO fund_redemption_tax_preview_allocations
                    (preview_id, investment_lot_id, quantity, allocated_cost_basis, gross_amount, taxable_gain, estimated_tax, estimated_iof)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, previewId, allocation.get("lotId"), allocation.get("quantity"),
                    allocation.get("allocatedCostBasis"), allocation.get("grossAmount"),
                    allocation.get("taxableGain"), allocation.get("estimatedTax"), allocation.get("estimatedIof"));
        }
        audit(owner.getId(), "REDEMPTION_PREVIEW", previewId, "CALCULATED",
                "strategy=" + request.strategy() + "; quantity=" + request.quantity());
        return Map.ofEntries(
                Map.entry("id", previewId),
                Map.entry("strategy", request.strategy()),
                Map.entry("quantity", allocatedQuantity),
                Map.entry("grossAmount", gross),
                Map.entry("allocatedCostBasis", costTotal),
                Map.entry("taxableGain", gain),
                Map.entry("incomeTaxRate", displayedRate),
                Map.entry("estimatedIncomeTax", tax),
                Map.entry("estimatedIof", estimatedIof),
                Map.entry("comeCotasCredit", credit),
                Map.entry("estimatedTaxDue", due),
                Map.entry("investorTaxSettingsId", investorSettings.id() == null ? "" : investorSettings.id().toString()),
                Map.entry("investorIncomeTaxEnabled", investorIncomeTaxEnabled),
                Map.entry("investorIofEnabled", investorIofEnabled),
                Map.entry("allocations", allocations),
                Map.entry("taxEstimateAvailable", taxEstimateAvailable),
                Map.entry("warnings", !taxEstimateAvailable
                        ? List.of("No confirmed tax rule or holding-period bracket covers every selected lot; tax estimate is incomplete.")
                        : List.of("Rates are selected by fund classification and calendar holding days. Preview only; confirm current legal treatment before recording a redemption.")));
    }


    @GetMapping("/lots/{lotId}/snapshots")
    public List<Map<String, Object>> snapshots(@PathVariable UUID lotId,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        ownedLot(lotId, owner.getId());
        return jdbc.queryForList("""
                SELECT id, snapshot_date AS "snapshotDate", lot_quantity AS quantity,
                       unit_price AS "unitPrice", gross_market_value AS "marketValue",
                       acquisition_cost_basis AS "costBasis", taxable_gain_basis AS "taxableGain",
                       income_tax_rate AS "incomeTaxRate", come_cotas_rate AS "comeCotasRate",
                       come_cotas_advance AS "comeCotasAdvance", provenance, tax_rule_id AS "taxRuleId",
                       calculation_memory AS "calculationMemory", created_at AS "createdAt"
                  FROM investment_lot_tax_snapshots
                 WHERE investment_lot_id = ? AND owner_id = ?
                 ORDER BY snapshot_date DESC, created_at DESC
                """, lotId, owner.getId());
    }

    @PostMapping("/adjustments")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createAdjustment(@Valid @RequestBody TaxAdjustmentRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        ownedLot(request.lotId(), owner.getId());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO investment_lot_tax_adjustments
                (id, owner_id, investment_lot_id, adjustment_date, adjustment_type, amount,
                 reason, evidence_reference, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, owner.getId(), request.lotId(), request.adjustmentDate(),
                request.adjustmentType(), request.amount(), request.reason(),
                request.evidenceReference(), owner.getId());
        audit(owner.getId(), "LOT_TAX_ADJUSTMENT", id, "RECORDED", request.reason());
        return Map.of("id", id, "lotId", request.lotId(), "adjustmentDate", request.adjustmentDate(),
                "adjustmentType", request.adjustmentType(), "amount", request.amount(), "reason", request.reason());
    }

    @PostMapping("/events/{eventId}/snapshots")
    @Transactional
    public Map<String, Object> attachEventSnapshots(@PathVariable UUID eventId,
            @Valid @RequestBody EventSnapshotsRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        Boolean eventExists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM fund_tax_events WHERE id = ? AND owner_id = ?)",
                Boolean.class, eventId, owner.getId());
        if (!Boolean.TRUE.equals(eventExists)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tax event not found");
        int attached = 0;
        for (UUID snapshotId : request.snapshotIds()) {
            Boolean selectedFund = jdbc.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM investment_lot_tax_snapshots s
                        JOIN fund_tax_event_instruments i ON i.instrument_id = s.instrument_id
                        WHERE s.id = ? AND s.owner_id = ? AND i.event_id = ?)
                    """, Boolean.class, snapshotId, owner.getId(), eventId);
            if (!Boolean.TRUE.equals(selectedFund)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Snapshot is not owned by this user or its fund was not selected for this event");
            }
            attached += jdbc.update("""
                    INSERT INTO fund_tax_event_lots (event_id, snapshot_id)
                    VALUES (?, ?) ON CONFLICT DO NOTHING
                    """, eventId, snapshotId);
        }
        audit(owner.getId(), "SPECIAL_EVENT", eventId, "SNAPSHOTS_ATTACHED", "snapshots=" + attached);
        return Map.of("eventId", eventId, "snapshotsAttached", attached);
    }


    @PostMapping("/redemptions")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> executeRedemption(@Valid @RequestBody RedemptionExecutionRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        List<Map<String, Object>> existing = jdbc.queryForList("""
                SELECT investment_transaction_id AS "transactionId"
                  FROM fund_redemption_tax_executions
                 WHERE preview_id = ? AND owner_id = ?
                """, request.previewId(), owner.getId());
        if (!existing.isEmpty()) {
            return Map.of("previewId", request.previewId(), "transactionId", existing.getFirst().get("transactionId"),
                    "replayed", true);
        }
        List<Map<String, Object>> previews = jdbc.queryForList("""
                SELECT portfolio_id, instrument_id, preview_date, requested_quantity, unit_price, allocation_strategy,
                       estimated_income_tax, estimated_iof, allocation_details
                  FROM fund_redemption_tax_previews WHERE id = ? AND owner_id = ?
                """, request.previewId(), owner.getId());
        if (previews.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Redemption preview not found");
        Map<String, Object> preview = previews.getFirst();
        LocalDate previewDate = (LocalDate) preview.get("preview_date");
        if (!previewDate.equals(request.tradeDate()) || request.settlementDate().isBefore(request.tradeDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Trade date must match the preview date and settlement cannot precede trade date");
        }
        if ((request.manualIncomeTaxAmount() != null || request.manualIofAmount() != null)
                && (request.manualTaxReason() == null || request.manualTaxReason().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A reason is required when manually reporting tax amounts");
        }
        String strategy = (String) preview.get("allocation_strategy");
        LotAllocationMethod method = LotAllocationMethod.valueOf(strategy);
        if (method == LotAllocationMethod.MANUAL || method == LotAllocationMethod.LOWEST_TAX) {
            Map<UUID, BigDecimal> plan = new java.util.LinkedHashMap<>();
            for (Map<String, Object> allocation : jdbc.queryForList("""
                    SELECT investment_lot_id, quantity
                      FROM fund_redemption_tax_preview_allocations WHERE preview_id = ?
                    """, request.previewId())) {
                plan.put((UUID) allocation.get("investment_lot_id"), (BigDecimal) allocation.get("quantity"));
            }
            if (plan.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Preview allocation plan is missing");
            LotAccountingService.setManualAllocationPlan(plan);
        }
        try {
            var result = transactions.createWithAccount(
                    (UUID) preview.get("portfolio_id"),
                    (UUID) preview.get("instrument_id"),
                    InvestmentTransactionSide.SELL,
                    (BigDecimal) preview.get("requested_quantity"),
                    (BigDecimal) preview.get("unit_price"),
                    BigDecimal.ZERO,
                    request.tradeDate(),
                    request.settlementDate(),
                    owner,
                    idempotencyKey,
                    method,
                    null,
                    null,
                    request.accountId(),
                    false,
                    null);
            UUID transactionId = result.transaction().getId();
            jdbc.update("""
                    INSERT INTO fund_redemption_tax_executions
                    (id, preview_id, owner_id, investment_transaction_id)
                    VALUES (?, ?, ?, ?)
                    """, UUID.randomUUID(), request.previewId(), owner.getId(), transactionId);
            jdbc.update("""
                    INSERT INTO investment_transaction_tax_entries
                    (id, investment_transaction_id, owner_id, version_number,
                     calculated_income_tax_amount, calculated_iof_amount, calculation_details,
                     manual_income_tax_amount, manual_iof_amount, reason, evidence_reference)
                    VALUES (?, ?, ?, 1, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?)
                    """, UUID.randomUUID(), transactionId, owner.getId(),
                    preview.get("estimated_income_tax"), preview.get("estimated_iof"),
                    preview.get("allocation_details"), request.manualIncomeTaxAmount(), request.manualIofAmount(),
                    request.manualTaxReason(), request.taxEvidenceReference());
            audit(owner.getId(), "FUND_REDEMPTION", transactionId, "EXECUTED",
                    "previewId=" + request.previewId() + "; strategy=" + strategy
                    + "; manualIR=" + request.manualIncomeTaxAmount()
                    + "; manualIOF=" + request.manualIofAmount());
            return Map.of("previewId", request.previewId(), "transactionId", transactionId,
                    "replayed", result.replayed(), "strategy", strategy);
        } finally {
            if (method == LotAllocationMethod.MANUAL || method == LotAllocationMethod.LOWEST_TAX) LotAccountingService.clearManualAllocationPlan();
        }
    }


    @PostMapping("/come-cotas/preview")
    @Transactional
    public Map<String, Object> calculateRegularComeCotas(@Valid @RequestBody ComeCotasRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        requireOwnedPortfolio(request.portfolioId(), owner.getId());
        requireFund(request.instrumentId());
        Boolean scheduledMonth = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM fund_tax_rules
                 WHERE instrument_id = ? AND review_status = 'CONFIRMED'
                   AND come_cotas_enabled = TRUE AND come_cotas_rate IS NOT NULL
                   AND effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                   AND ? = ANY(come_cotas_months))
                """, Boolean.class, request.instrumentId(), request.referenceDate(), request.referenceDate(),
                request.referenceDate().getMonthValue());
        if (!Boolean.TRUE.equals(scheduledMonth)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No confirmed come-cotas rule is active for this fund and calendar month");
        }
        return calculateComeCotas(owner.getId(), request.portfolioId(), request.instrumentId(),
                request.referenceDate(), request.unitPrice(), null);
    }

    @PostMapping("/events/{eventId}/calculate")
    @Transactional
    public Map<String, Object> calculateSpecialComeCotas(@PathVariable UUID eventId,
            @Valid @RequestBody SpecialComeCotasCalculationRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        requireOwnedPortfolio(request.portfolioId(), owner.getId());
        requireFund(request.instrumentId());
        List<Map<String, Object>> events = jdbc.queryForList("""
                SELECT event_date FROM fund_tax_events
                 WHERE id = ? AND owner_id = ? AND event_type = 'SPECIAL_COME_COTAS'
                """, eventId, owner.getId());
        if (events.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Special come-cotas event not found");
        Boolean selected = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM fund_tax_event_instruments
                 WHERE event_id = ? AND instrument_id = ?)
                """, Boolean.class, eventId, request.instrumentId());
        if (!Boolean.TRUE.equals(selected)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "This fund was not explicitly selected for the special event");
        }
        LocalDate eventDate = (LocalDate) events.getFirst().get("event_date");
        return calculateComeCotas(owner.getId(), request.portfolioId(), request.instrumentId(),
                eventDate, request.unitPrice(), eventId);
    }

    private Map<String, Object> calculateComeCotas(UUID ownerId, UUID portfolioId, UUID instrumentId,
            LocalDate date, BigDecimal unitPrice, UUID eventId) {
        requireOnshoreFundForAutomaticBrazilianTax(instrumentId, portfolioId, ownerId);
        InvestorTaxSettingsService.TaxSettings investorSettings = effectiveInvestorSettings(portfolioId, ownerId, date);
        if (!investorSettings.incomeTaxEnabled()) {
            UUID auditId = eventId == null ? UUID.randomUUID() : eventId;
            audit(ownerId, eventId == null ? "REGULAR_COME_COTAS" : "SPECIAL_COME_COTAS",
                    auditId, "SKIPPED_INVESTOR_IR_EXEMPT",
                    "portfolioId=" + portfolioId + "; investorTaxSettingsId=" + investorSettings.id());
            return Map.of("instrumentId", instrumentId, "referenceDate", date, "lotsProcessed", 0,
                    "comeCotasRate", BigDecimal.ZERO, "newTaxAdvance", BigDecimal.ZERO,
                    "eventId", eventId == null ? "" : eventId, "investorTaxSettingsId",
                    investorSettings.id() == null ? "" : investorSettings.id().toString(),
                    "investorIncomeTaxEnabled", false, "provenance", "SKIPPED_INVESTOR_IR_EXEMPT");
        }
        Map<String, Object> rule = activeRule(instrumentId, date);
        if (rule == null || !Boolean.TRUE.equals(rule.get("come_cotas_enabled"))
                || rule.get("come_cotas_rate") == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A confirmed come-cotas rule is not available for the selected date");
        }
        BigDecimal rate = (BigDecimal) rule.get("come_cotas_rate");
        List<Map<String, Object>> lots = jdbc.queryForList("""
                SELECT id, quantity_remaining, remaining_cost_basis
                  FROM investment_lots WHERE owner_id = ? AND portfolio_id = ? AND instrument_id = ?
                   AND superseded_at IS NULL AND quantity_remaining > 0 AND origin <> 'SHORT_OPENING'
                """, ownerId, portfolioId, instrumentId);
        if (lots.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No open fund lots to process");
        BigDecimal totalAdvance = BigDecimal.ZERO;
        int processed = 0;
        UUID ruleId = (UUID) rule.get("id");
        for (Map<String, Object> lot : lots) {
            UUID lotId = (UUID) lot.get("id");
            BigDecimal quantity = (BigDecimal) lot.get("quantity_remaining");
            BigDecimal cost = (BigDecimal) lot.get("remaining_cost_basis");
            BigDecimal marketValue = quantity.multiply(unitPrice).setScale(8, RoundingMode.HALF_UP);
            BigDecimal gain = marketValue.subtract(cost).max(BigDecimal.ZERO);
            BigDecimal currentAdvance = gain.multiply(rate).setScale(8, RoundingMode.HALF_UP);
            BigDecimal previousAdvance = jdbc.queryForObject("""
                    SELECT COALESCE((
                        SELECT s.come_cotas_advance * ? / NULLIF(s.lot_quantity, 0)
                          FROM investment_lot_tax_snapshots s
                         WHERE s.owner_id = ? AND s.investment_lot_id = ? AND s.snapshot_date <= ?
                         ORDER BY s.snapshot_date DESC, s.created_at DESC LIMIT 1), 0)
                    """, BigDecimal.class, quantity, ownerId, lotId, date);
            BigDecimal adjustmentCredit = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(a.amount), 0) FROM investment_lot_tax_adjustments a
                     WHERE a.owner_id = ? AND a.investment_lot_id = ?
                       AND a.adjustment_type = 'COME_COTAS_CREDIT' AND a.adjustment_date <= ?
                       AND a.adjustment_date > COALESCE((
                           SELECT MAX(s.snapshot_date) FROM investment_lot_tax_snapshots s
                            WHERE s.owner_id = a.owner_id AND s.investment_lot_id = a.investment_lot_id
                              AND s.snapshot_date <= ?), DATE '0001-01-01')
                    """, BigDecimal.class, ownerId, lotId, date, date);
            BigDecimal cumulativeAdvance = previousAdvance.add(adjustmentCredit).add(currentAdvance);
            UUID snapshotId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO investment_lot_tax_snapshots
                    (id, owner_id, portfolio_id, instrument_id, investment_lot_id, snapshot_date,
                     lot_quantity, unit_price, gross_market_value, acquisition_cost_basis, taxable_gain_basis,
                     income_tax_rate, come_cotas_rate, come_cotas_advance, tax_rule_id, provenance, calculation_memory)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'CALCULATED', CAST(? AS jsonb))
                    """, snapshotId, ownerId, portfolioId, instrumentId, lotId, date, quantity, unitPrice,
                    marketValue, cost, gain, rule.get("income_tax_rate"), rate, cumulativeAdvance, ruleId,
                    "{\"calculation\":\"COME_COTAS\",\"rate\":\"" + rate + "\",\"eventId\":\""
                            + (eventId == null ? "" : eventId) + "\"}");
            if (eventId != null) {
                jdbc.update("INSERT INTO fund_tax_event_lots (event_id, snapshot_id) VALUES (?, ?)",
                        eventId, snapshotId);
            }
            totalAdvance = totalAdvance.add(currentAdvance);
            processed++;
        }
        audit(ownerId, eventId == null ? "REGULAR_COME_COTAS" : "SPECIAL_COME_COTAS",
                eventId == null ? UUID.randomUUID() : eventId, "CALCULATED",
                "instrumentId=" + instrumentId + "; lots=" + processed + "; advance=" + totalAdvance);
        return Map.of("instrumentId", instrumentId, "referenceDate", date, "lotsProcessed", processed,
                "comeCotasRate", rate, "newTaxAdvance", totalAdvance, "eventId", eventId == null ? "" : eventId,
                "provenance", "CALCULATED");
    }

    @GetMapping("/audit")
    public List<Map<String, Object>> auditHistory(@AuthenticationPrincipal Object principal) {
        User owner = users.getAuthenticatedUser(principal);
        return jdbc.queryForList("""
                SELECT id, aggregate_type AS "aggregateType", aggregate_id AS "aggregateId",
                       action, actor_id AS "actorId", reason, before_state AS "beforeState",
                       after_state AS "afterState", created_at AS "createdAt"
                  FROM fund_tax_audit_history WHERE owner_id = ?
                 ORDER BY created_at DESC LIMIT 200
                """, owner.getId());
    }

    private BigDecimal resolveIncomeTaxRate(String taxRegime, long holdingDays,
            BigDecimal fallbackRate, LocalDate referenceDate) {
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
            return resolveIncomeTaxRate("LONG_TERM", holdingDays, fallbackRate, referenceDate);
        }
        return rates.isEmpty() ? null : rates.getFirst();
    }

    private Map<String, Object> activeRule(UUID instrumentId, LocalDate date) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, income_tax_rate, come_cotas_rate, come_cotas_enabled, iof_enabled, tax_regime
                  FROM fund_tax_rules WHERE instrument_id = ? AND review_status = 'CONFIRMED'
                   AND effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                 ORDER BY version_number DESC LIMIT 1
                """, instrumentId, date, date);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private UUID activeRuleId(UUID instrumentId, LocalDate date) {
        Map<String, Object> rule = activeRule(instrumentId, date);
        return rule == null ? null : (UUID) rule.get("id");
    }

    private Map<String, Object> ownedLot(UUID lotId, UUID ownerId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, owner_id, portfolio_id, instrument_id, quantity_remaining, remaining_cost_basis
                  FROM investment_lots WHERE id = ? AND owner_id = ? AND superseded_at IS NULL
                """, lotId, ownerId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Investment lot not found");
        return rows.getFirst();
    }

    private InvestorTaxSettingsService.TaxSettings effectiveInvestorSettings(
            UUID portfolioId, UUID ownerId, LocalDate date) {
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

    private void requireOwnedPortfolio(UUID portfolioId, UUID ownerId) {
        Boolean exists = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM portfolios WHERE id = ? AND owner_id = ?)",
                Boolean.class, portfolioId, ownerId);
        if (!Boolean.TRUE.equals(exists)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Portfolio not found");
    }

    private void requireOnshoreFundForAutomaticBrazilianTax(
            UUID instrumentId, UUID portfolioId, UUID ownerId) {
        List<Map<String, Object>> profiles = jdbc.queryForList("""
                SELECT ii.fund_domicile AS "fundDomicile",
                       i.type AS "investorType",
                       i.tax_residency_status AS "taxResidencyStatus",
                       i.tax_residence_country_code AS "taxResidenceCountryCode"
                  FROM public.investment_instruments ii
                  LEFT JOIN public.portfolios p ON p.id = ? AND p.owner_id = ?
                  LEFT JOIN public.investors i ON i.id = p.investor_id AND i.owner_id = p.owner_id
                 WHERE ii.id = ?
                   AND ii.asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND')
                """, portfolioId, ownerId, instrumentId);
        if (profiles.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fund instrument not found");
        }
        Map<String, Object> profile = profiles.getFirst();
        if (!"ONSHORE".equals(profile.get("fundDomicile"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Automatic Brazilian fund tax and come-cotas require an explicitly classified onshore fund");
        }
        if (!"INDIVIDUAL".equals(profile.get("investorType"))
                || !"BRAZIL_RESIDENT".equals(profile.get("taxResidencyStatus"))
                || !"BR".equals(profile.get("taxResidenceCountryCode"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Automatic Brazilian individual fund tax and come-cotas require a linked Brazilian tax-resident individual investor; use reviewed actual tax values for other profiles");
        }
    }

    private void requireFund(UUID instrumentId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM investment_instruments
                 WHERE id = ? AND asset_class IN ('INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'))
                """, Boolean.class, instrumentId);
        if (!Boolean.TRUE.equals(exists)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fund instrument not found");
    }

    private void validateRate(BigDecimal rate, String label) {
        if (rate != null && (rate.signum() < 0 || rate.compareTo(BigDecimal.ONE) > 0))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + " must be between 0 and 1");
    }

    private void audit(UUID ownerId, String type, UUID id, String action, String reason) {
        jdbc.update("""
                INSERT INTO fund_tax_audit_history
                (id, owner_id, aggregate_type, aggregate_id, action, actor_id, reason)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), ownerId, type, id, action, ownerId, reason);
    }

    private String allocationsJson(List<Map<String, Object>> allocations) {
        return allocations.stream().map(a -> "{\"lotId\":\"" + a.get("lotId")
                + "\",\"quantity\":\"" + a.get("quantity")
                + "\",\"acquisitionDate\":\"" + a.get("acquisitionDate")
                + "\",\"holdingDays\":" + a.get("holdingDays")
                + ",\"allocatedCostBasis\":" + a.get("allocatedCostBasis")
                + ",\"grossAmount\":" + a.get("grossAmount")
                + ",\"taxableGain\":" + a.get("taxableGain")
                + ",\"incomeTaxRate\":" + a.get("incomeTaxRate")
                + ",\"estimatedIof\":" + a.get("estimatedIof")
                + ",\"estimatedIncomeTax\":" + a.get("estimatedTax") + "}")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private String escapeJson(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }

    public record TaxRuleRequest(
            @NotNull LocalDate effectiveFrom, LocalDate effectiveTo,
            boolean comeCotasEnabled, boolean iofEnabled, BigDecimal comeCotasRate, List<Integer> comeCotasMonths,
            BigDecimal incomeTaxRate, String taxRegime, String sourceType,
            @Size(max = 1500) String sourceReference, @Size(max = 4000) String evidenceText,
            String reviewStatus) {}

    public record SpecialEventRequest(
            @NotNull LocalDate eventDate, String eventType, @NotBlank @Size(max = 500) String description,
            @NotBlank @Size(max = 2000) String justification, @Size(max = 1500) String evidenceReference,
            @NotEmpty List<UUID> instrumentIds) {}

    public record SnapshotRequest(@NotNull UUID lotId, @NotNull LocalDate snapshotDate,
            @NotNull @DecimalMin("0.00000001") BigDecimal unitPrice,
            @DecimalMin("0.00") BigDecimal comeCotasAdvance,
            @NotBlank @Size(max = 1000) String reason) {}

    public record ComeCotasRequest(@NotNull UUID portfolioId, @NotNull UUID instrumentId,
            @NotNull LocalDate referenceDate, @NotNull @DecimalMin("0.00000001") BigDecimal unitPrice) {}

    public record SpecialComeCotasCalculationRequest(@NotNull UUID portfolioId, @NotNull UUID instrumentId,
            @NotNull @DecimalMin("0.00000001") BigDecimal unitPrice) {}

    public record RedemptionExecutionRequest(@NotNull UUID previewId, @NotNull UUID accountId,
            @NotNull LocalDate tradeDate, @NotNull LocalDate settlementDate,
            @DecimalMin("0.00") BigDecimal manualIncomeTaxAmount,
            @DecimalMin("0.00") BigDecimal manualIofAmount,
            @Size(max = 1000) String manualTaxReason,
            @Size(max = 1500) String taxEvidenceReference) {}

    public record TaxAdjustmentRequest(@NotNull UUID lotId, @NotNull LocalDate adjustmentDate,
            @NotBlank String adjustmentType, @NotNull BigDecimal amount,
            @NotBlank @Size(max = 1000) String reason, @Size(max = 1500) String evidenceReference) {}

    public record EventSnapshotsRequest(@NotEmpty List<UUID> snapshotIds) {}

    public record RedemptionPreviewRequest(@NotNull UUID portfolioId, @NotNull UUID instrumentId,
            @NotNull LocalDate previewDate, @NotNull @DecimalMin("0.00000001") BigDecimal quantity,
            @NotNull @DecimalMin("0.00000001") BigDecimal unitPrice,
            @NotBlank String strategy, List<ManualAllocation> manualAllocations) {}

    public record ManualAllocation(@NotNull UUID lotId,
            @NotNull @DecimalMin("0.00000001") BigDecimal quantity) {}
}
