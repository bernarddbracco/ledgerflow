package com.bracco.ledgerflow.bond;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.investment.BrazilianInvestmentTaxRates;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorTaxSettingsService;
import com.bracco.ledgerflow.investor.InvestorType;
import com.bracco.ledgerflow.investment.InvestmentLotOrigin;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioCashEntryType;
import com.bracco.ledgerflow.portfolio.dto.PortfolioCashLedgerEntryResponse;
import com.bracco.ledgerflow.portfolio.PortfolioCashLedgerService;
import com.bracco.ledgerflow.portfolio.PortfolioPosition;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.portfolio.PortfolioStatus;
import com.bracco.ledgerflow.portfolio.dto.ReversePortfolioCashEntryRequest;
import com.bracco.ledgerflow.user.User;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BondPaymentEventService {
    private static final int SCALE = 8;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
    private static final String STANDARD_REGRESSIVE = "STANDARD_REGRESSIVE";
    private static final List<String> TAX_REGIMES = List.of(
            STANDARD_REGRESSIVE, "INCOME_TAX_EXEMPT", "EXEMPT");
    private static final List<String> TAX_SOURCES = List.of(
            "BROKER_STATEMENT", "BANK_STATEMENT", "MANUAL", "OTHER");

    private final JdbcTemplate jdbc;
    private final InvestmentInstrumentRepository instruments;
    private final PortfolioRepository portfolios;
    private final InvestmentLotRepository lots;
    private final PortfolioPositionRepository positions;
    private final PortfolioCashLedgerService cashLedger;
    private final InvestorTaxSettingsService investorTaxSettingsService;

    public BondPaymentEventService(
            JdbcTemplate jdbc,
            InvestmentInstrumentRepository instruments,
            PortfolioRepository portfolios,
            InvestmentLotRepository lots,
            PortfolioPositionRepository positions,
            PortfolioCashLedgerService cashLedger,
            InvestorTaxSettingsService investorTaxSettingsService) {
        this.jdbc = jdbc;
        this.instruments = instruments;
        this.portfolios = portfolios;
        this.lots = lots;
        this.positions = positions;
        this.cashLedger = cashLedger;
        this.investorTaxSettingsService = investorTaxSettingsService;
    }

    @Transactional
    public Map<String, Object> create(
            User owner, CreateBondPaymentEventRequest request, String idempotencyKey) {
        if (owner == null || owner.getId() == null || request == null
                || request.instrumentId() == null || request.eventType() == null
                || request.paymentDate() == null || request.nickname() == null
                || request.nickname().isBlank()) {
            throw new IllegalArgumentException("Owner, bond, event type, nickname and payment date are required");
        }
        validateIdempotencyKey(idempotencyKey);
        InvestmentInstrument instrument = instruments.findById(request.instrumentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bond instrument was not found"));
        if (instrument.getAssetClass() != AssetClass.FIXED_INCOME) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bond payment events require a fixed-income instrument");
        }
        BondTerms bond = loadBondTerms(instrument.getId());
        if (bond.maturityDate() != null && request.paymentDate().isAfter(bond.maturityDate())
                && request.eventType() != CreateBondPaymentEventRequest.EventType.MATURITY) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Coupon and amortization payments cannot occur after bond maturity");
        }
        if (request.eventType() == CreateBondPaymentEventRequest.EventType.MATURITY
                && (bond.maturityDate() == null || request.paymentDate().isBefore(bond.maturityDate()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Maturity payment date cannot precede the bond maturity date");
        }
        LocalDate accrualStart = bond.accrualStartDate() != null ? bond.accrualStartDate() : bond.issueDate();
        if (accrualStart != null && request.paymentDate().isBefore(accrualStart)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Bond payment date cannot precede the issue/accrual start date");
        }

        CouponTerms coupon = resolveCoupon(instrument.getId(), request.couponId(), request.paymentDate());
        boolean interestReincorporated = request.interestReincorporated() != null
                ? request.interestReincorporated()
                : coupon != null && coupon.interestReincorporated();
        if (request.eventType() == CreateBondPaymentEventRequest.EventType.MATURITY
                && (interestReincorporated || request.couponId() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Maturity payments use the maturity PU and cannot be marked as reinvested coupon interest");
        }

        // Tax is resolved per portfolio from the linked investor's effective tax profile and bond domicile.
        // The request field remains accepted for backward compatibility, but no longer overrides a known profile.
        String legacyTaxRegime = request.taxRegime() == null || request.taxRegime().isBlank()
                ? STANDARD_REGRESSIVE : request.taxRegime().trim().toUpperCase();
        if (!TAX_REGIMES.contains(legacyTaxRegime)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported legacy fixed-income tax regime");
        }
        String taxRegime = "INVESTOR_PROFILE";
        if (instrument.getCurrency() == null || instrument.getCurrency().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bond currency is not configured");
        }
        BigDecimal fxRateToBrl = request.fxRateToBrl();
        String fxRateSource = request.fxRateSource() == null || request.fxRateSource().isBlank()
                ? null : request.fxRateSource().trim();
        if ("BRL".equalsIgnoreCase(instrument.getCurrency())) {
            fxRateToBrl = fxRateToBrl == null ? BigDecimal.ONE : fxRateToBrl;
            fxRateSource = null;
        } else if (fxRateToBrl == null || fxRateToBrl.signum() <= 0
                || fxRateSource == null || fxRateSource.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A positive event-date exchange rate to BRL and its source are required for foreign-currency bonds");
        }
        fxRateToBrl = fxRateToBrl.setScale(12, RoundingMode.HALF_UP);

        BigDecimal interestPu = normalizeOptionalPu(request.interestPu());
        BigDecimal amortizedPu = normalizeOptionalPu(request.amortizedPu());
        BigDecimal maturityPu = normalizeOptionalPu(request.maturityPu());
        BigDecimal totalPu;
        switch (request.eventType()) {
            case COUPON -> {
                if (interestPu.signum() <= 0 || amortizedPu.signum() != 0 || maturityPu.signum() != 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Coupon events require a positive interest PU and no amortized or maturity PU");
                }
                totalPu = interestPu;
            }
            case AMORTIZATION -> {
                if (amortizedPu.signum() <= 0 || maturityPu.signum() != 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Amortization events require a positive amortized PU and no maturity PU");
                }
                totalPu = interestPu.add(amortizedPu).setScale(SCALE, RoundingMode.HALF_UP);
            }
            case MATURITY -> {
                if (maturityPu.signum() <= 0 || interestPu.signum() != 0 || amortizedPu.signum() != 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Maturity events require a positive maturity PU and no separate interest or amortization PU");
                }
                totalPu = maturityPu;
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported bond payment event type");
        }

        String fingerprint = sha256(request.instrumentId() + "|" + request.couponId() + "|"
                + request.eventType() + "|" + request.nickname().trim() + "|" + request.paymentDate()
                + "|" + interestPu.toPlainString() + "|" + amortizedPu.toPlainString() + "|"
                + maturityPu.toPlainString() + "|" + interestReincorporated + "|" + taxRegime
                + "|" + fxRateToBrl.toPlainString() + "|" + fxRateSource);
        List<Map<String, Object>> existing = jdbc.queryForList("""
                SELECT id, request_fingerprint
                  FROM public.bond_payment_events
                 WHERE owner_id = ? AND idempotency_key = ?
                """, owner.getId(), idempotencyKey);
        if (!existing.isEmpty()) {
            if (!fingerprint.equals(existing.getFirst().get("request_fingerprint"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Idempotency key was already used with a different bond payment event");
            }
            return detail(owner, (UUID) existing.getFirst().get("id"));
        }
        List<Map<String, Object>> identical = jdbc.queryForList("""
                SELECT id FROM public.bond_payment_events
                 WHERE owner_id = ? AND request_fingerprint = ?
                """, owner.getId(), fingerprint);
        if (!identical.isEmpty()) {
            return detail(owner, (UUID) identical.getFirst().get("id"));
        }
        List<Map<String, Object>> sameDate = jdbc.queryForList("""
                SELECT id FROM public.bond_payment_events
                 WHERE owner_id = ? AND instrument_id = ? AND payment_date = ?
                """, owner.getId(), instrument.getId(), request.paymentDate());
        if (!sameDate.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A bond payment event is already registered for this bond and payment date");
        }
        validateChronology(owner.getId(), instrument.getId(), request.paymentDate());

        boolean positionChanging = request.eventType() != CreateBondPaymentEventRequest.EventType.COUPON
                || interestReincorporated;
        UUID eventId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        jdbc.update("""
                INSERT INTO public.bond_payment_events (
                    id, owner_id, instrument_id, bond_coupon_id, event_type, nickname, payment_date,
                    currency, interest_pu, amortized_pu, maturity_pu, total_pu,
                    interest_reincorporated, tax_regime, fx_rate_to_brl, fx_rate_source, idempotency_key, request_fingerprint, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, eventId, owner.getId(), instrument.getId(), request.couponId(),
                request.eventType().name(), request.nickname().trim(), request.paymentDate(),
                instrument.getCurrency(), nullablePu(interestPu), nullablePu(amortizedPu),
                nullablePu(maturityPu), totalPu, interestReincorporated, taxRegime, fxRateToBrl, fxRateSource,
                idempotencyKey, fingerprint, Timestamp.from(createdAt));

        List<UUID> portfolioIds = jdbc.queryForList("""
                SELECT portfolio_id
                  FROM public.investment_lots
                 WHERE owner_id = ? AND instrument_id = ? AND superseded_at IS NULL
                UNION
                SELECT pp.portfolio_id
                  FROM public.portfolio_positions pp
                  JOIN public.portfolios pf ON pf.id = pp.portfolio_id
                 WHERE pf.owner_id = ? AND pp.instrument_id = ? AND pp.quantity <> 0
                 ORDER BY portfolio_id
                """, UUID.class, owner.getId(), instrument.getId(), owner.getId(), instrument.getId());
        if (portfolioIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "No portfolio currently holds an active lot of this bond");
        }

        int processedPortfolios = 0;
        for (UUID portfolioId : portfolioIds) {
            Portfolio portfolio = portfolios.findByIdAndOwnerIdForUpdate(portfolioId, owner.getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Portfolio was not found"));
            if (portfolio.getStatus() != PortfolioStatus.ACTIVE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Bond payment events cannot be processed in an archived portfolio");
            }
            Investor investor = portfolio.getInvestor();
            boolean investorIncomeTaxEnabled = true;
            boolean investorIofEnabled = true;
            UUID investorTaxSettingsId = null;
            if (investor != null) {
                InvestorTaxSettingsService.TaxSettings settings = investorTaxSettingsService.effective(
                        investor.getId(), owner.getId(), request.paymentDate());
                investorIncomeTaxEnabled = settings.incomeTaxEnabled();
                investorIofEnabled = settings.iofEnabled();
                investorTaxSettingsId = settings.id();
            }
            TaxTreatment taxTreatment = resolveTaxTreatment(investor, bond, legacyTaxRegime, request.paymentDate(), request.eventType());
            if (positionChanging && hasLaterSales(owner.getId(), portfolioId, instrument.getId(), request.paymentDate())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Principal amortization, maturity and reinvested interest must be registered before later sales");
            }

            List<InvestmentLot> activeLots = lots.findAllActiveForReprocessing(portfolioId, instrument.getId());
            if (activeLots.stream().anyMatch(lot -> lot.getOrigin() == InvestmentLotOrigin.SHORT_OPENING
                    && lot.getQuantityRemaining().signum() > 0)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Bond payment events cannot be applied while the portfolio has an open short lot");
            }

            PortfolioPosition position = positions.findByPortfolioIdAndInstrumentIdForUpdate(portfolioId, instrument.getId())
                    .orElse(null);
            BigDecimal quantityBefore = position == null ? sumCurrentQuantity(activeLots) : position.getQuantity();
            BigDecimal costBasisBefore = position == null ? sumCurrentCostBasis(activeLots) : position.getCostBasis();
            if (quantityBefore.signum() < 0 || costBasisBefore.signum() < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Bond position contains a negative quantity or cost basis");
            }
            if (position != null && (quantityBefore.compareTo(sumCurrentQuantity(activeLots)) != 0
                    || costBasisBefore.compareTo(sumCurrentCostBasis(activeLots)) != 0)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Bond position projection does not match its active lot balances; reconcile before recording payment");
            }

            List<LotPaymentAllocation> allocations = new ArrayList<>();
            BigDecimal eligibleQuantity = ZERO;
            BigDecimal portfolioInterest = ZERO;
            BigDecimal portfolioPrincipalAmortized = ZERO;
            BigDecimal portfolioPrincipalRedeemed = ZERO;
            BigDecimal portfolioLoss = ZERO;
            BigDecimal portfolioIr = ZERO;
            BigDecimal portfolioIof = ZERO;
            BigDecimal cashInterest = ZERO;
            BigDecimal cashPrincipal = ZERO;
            BigDecimal costBasisDelta = ZERO;
            List<InvestmentLot> supersededLots = new ArrayList<>();
            List<InvestmentLot> newLots = new ArrayList<>();

            for (InvestmentLot lot : activeLots) {
                if (lot.getOrigin() == InvestmentLotOrigin.SHORT_OPENING
                        || lot.getAcquisitionDate().isAfter(request.paymentDate())) {
                    continue;
                }
                HistoricalLotState historical = historicalState(lot, request.paymentDate());
                BigDecimal lotQuantity = historical.quantity();
                if (lotQuantity.signum() <= 0) continue;
                BigDecimal basisBefore = historical.costBasis();
                if (positionChanging && (lotQuantity.compareTo(lot.getQuantityRemaining()) != 0
                        || basisBefore.compareTo(lot.getRemainingCostBasis()) != 0)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Lot history is not aligned with the payment date; reconcile later transactions before applying this event");
                }

                long holdingDaysLong = ChronoUnit.DAYS.between(lot.getAcquisitionDate(), request.paymentDate());
                if (holdingDaysLong < 0 || holdingDaysLong > Integer.MAX_VALUE) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid bond lot holding period");
                }
                int holdingDays = (int) holdingDaysLong;
                BigDecimal interestAmount;
                BigDecimal principalAmortized = ZERO;
                BigDecimal principalRedeemed = ZERO;
                BigDecimal realizedLoss = ZERO;
                BigDecimal quantityAfter;
                BigDecimal basisAfter;
                if (request.eventType() == CreateBondPaymentEventRequest.EventType.MATURITY) {
                    BigDecimal maturityProceeds = maturityPu.multiply(lotQuantity).setScale(SCALE, RoundingMode.HALF_UP);
                    principalRedeemed = maturityProceeds.min(basisBefore);
                    interestAmount = maturityProceeds.subtract(basisBefore).max(BigDecimal.ZERO)
                            .setScale(SCALE, RoundingMode.HALF_UP);
                    realizedLoss = basisBefore.subtract(maturityProceeds).max(BigDecimal.ZERO)
                            .setScale(SCALE, RoundingMode.HALF_UP);
                    quantityAfter = ZERO;
                    basisAfter = ZERO;
                } else {
                    interestAmount = interestPu.multiply(lotQuantity).setScale(SCALE, RoundingMode.HALF_UP);
                    if (request.eventType() == CreateBondPaymentEventRequest.EventType.AMORTIZATION) {
                        principalAmortized = amortizedPu.multiply(lotQuantity).setScale(SCALE, RoundingMode.HALF_UP);
                        if (principalAmortized.compareTo(basisBefore) > 0) {
                            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                                    "Amortized principal exceeds the remaining cost basis of a bond lot");
                        }
                    }
                    quantityAfter = lotQuantity;
                    basisAfter = basisBefore.subtract(principalAmortized)
                            .add(interestReincorporated ? interestAmount : ZERO)
                            .setScale(SCALE, RoundingMode.HALF_UP);
                }

                TaxEstimate tax = calculateTax(interestAmount, holdingDays, taxTreatment, fxRateToBrl,
                        investorIncomeTaxEnabled, investorIofEnabled);
                InvestmentLot afterLot = null;
                if (positionChanging) {
                    afterLot = lot.copyAfterBondPayment(eventId, quantityAfter, basisAfter);
                    lot.supersede(createdAt);
                    supersededLots.add(lot);
                    newLots.add(afterLot);
                }
                allocations.add(new LotPaymentAllocation(
                        lot, afterLot, lotQuantity, interestAmount, principalAmortized, principalRedeemed,
                        realizedLoss, quantityAfter, basisBefore, basisAfter, holdingDays,
                        tax.incomeTaxRate(), tax.iofRate(), tax.incomeTax(), tax.iof(),
                        taxTreatment.code(), taxTreatment.collectionMode()));
                eligibleQuantity = eligibleQuantity.add(lotQuantity);
                portfolioInterest = portfolioInterest.add(interestAmount);
                portfolioPrincipalAmortized = portfolioPrincipalAmortized.add(principalAmortized);
                portfolioPrincipalRedeemed = portfolioPrincipalRedeemed.add(principalRedeemed);
                portfolioLoss = portfolioLoss.add(realizedLoss);
                portfolioIr = portfolioIr.add(tax.incomeTax());
                portfolioIof = portfolioIof.add(tax.iof());
                if (!interestReincorporated) cashInterest = cashInterest.add(interestAmount);
                cashPrincipal = cashPrincipal.add(principalAmortized).add(principalRedeemed);
                costBasisDelta = costBasisDelta.add(basisAfter.subtract(basisBefore));
            }

            if (eligibleQuantity.signum() <= 0) continue;
            if (positionChanging) {
                lots.saveAllAndFlush(supersededLots);
                lots.saveAllAndFlush(newLots);
            }

            BigDecimal quantityDelta = request.eventType() == CreateBondPaymentEventRequest.EventType.MATURITY
                    ? eligibleQuantity.negate() : ZERO;
            BigDecimal portfolioCostBasisDelta = positionChanging ? costBasisDelta : ZERO;
            if (positionChanging) {
                if (position == null) {
                    position = new PortfolioPosition(portfolio, instrument, instrument.getCurrency());
                    if (quantityBefore.signum() > 0) {
                        position.apply(InvestmentTransactionSide.BUY, quantityBefore,
                                costBasisBefore, eventId, createdAt);
                    }
                }
                position.applyBondPayment(quantityDelta, portfolioCostBasisDelta, eventId, createdAt);
                positions.saveAndFlush(position);
            }
            BigDecimal quantityAfter = position == null ? quantityBefore : position.getQuantity();
            BigDecimal costBasisAfter = position == null ? costBasisBefore : position.getCostBasis();

            BigDecimal grossCash = cashInterest.add(cashPrincipal).setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal calculatedTax = portfolioIr.add(portfolioIof).setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal netCash = "WITHHELD_AT_SOURCE".equals(taxTreatment.collectionMode())
                    ? grossCash.subtract(calculatedTax).setScale(SCALE, RoundingMode.HALF_UP) : grossCash;
            UUID interestEntryId = createCashEntry(
                    portfolioId, owner.getId(), instrument, request.paymentDate(),
                    PortfolioCashEntryType.INTEREST, cashInterest,
                    "Bond interest - " + request.nickname(), eventId);
            UUID principalEntryId = createCashEntry(
                    portfolioId, owner.getId(), instrument, request.paymentDate(),
                    PortfolioCashEntryType.AMORTIZATION, cashPrincipal,
                    "Bond principal payment - " + request.nickname(), eventId);
            UUID taxEntryId = "WITHHELD_AT_SOURCE".equals(taxTreatment.collectionMode())
                    ? createCashEntry(portfolioId, owner.getId(), instrument, request.paymentDate(),
                        PortfolioCashEntryType.TAX, calculatedTax,
                        "Bond withholding tax - " + request.nickname(), eventId)
                    : null;

            UUID portfolioAllocationId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO public.bond_payment_event_portfolios (
                        id, owner_id, event_id, portfolio_id, eligible_quantity,
                        interest_amount, principal_amortized_amount, principal_redeemed_amount,
                        realized_loss, gross_cash_amount, calculated_ir, calculated_iof, net_cash_amount,
                        quantity_before, quantity_after, cost_basis_before, cost_basis_after,
                        interest_cash_entry_id, principal_cash_entry_id, tax_cash_entry_id,
                        tax_treatment_code, tax_collection_mode, investor_tax_profile_snapshot, created_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)
                    """, portfolioAllocationId, owner.getId(), eventId, portfolioId, eligibleQuantity,
                    portfolioInterest, portfolioPrincipalAmortized, portfolioPrincipalRedeemed, portfolioLoss,
                    grossCash, portfolioIr, portfolioIof, netCash, quantityBefore, quantityAfter,
                    costBasisBefore, costBasisAfter, interestEntryId, principalEntryId, taxEntryId,
                    taxTreatment.code(), taxTreatment.collectionMode(), taxProfileSnapshot(investor, investorTaxSettingsId, investorIncomeTaxEnabled, investorIofEnabled),
                    Timestamp.from(createdAt));

            for (LotPaymentAllocation allocation : allocations) {
                jdbc.update("""
                        INSERT INTO public.bond_payment_event_lot_allocations (
                            id, owner_id, event_id, portfolio_id, lot_before_id, lot_after_id,
                            eligible_quantity, interest_amount, principal_amortized_amount,
                            principal_redeemed_amount, realized_loss, quantity_before, quantity_after,
                            cost_basis_before, cost_basis_after, holding_days, income_tax_rate, iof_rate,
                            calculated_ir, calculated_iof, tax_treatment_code, tax_collection_mode, created_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, UUID.randomUUID(), owner.getId(), eventId, portfolioId,
                        allocation.beforeLot().getId(),
                        allocation.afterLot() == null ? null : allocation.afterLot().getId(),
                        allocation.eligibleQuantity(), allocation.interestAmount(),
                        allocation.principalAmortizedAmount(), allocation.principalRedeemedAmount(),
                        allocation.realizedLoss(), allocation.eligibleQuantity(), allocation.quantityAfter(),
                        allocation.costBasisBefore(), allocation.costBasisAfter(), allocation.holdingDays(),
                        allocation.incomeTaxRate(), allocation.iofRate(), allocation.calculatedIr(),
                        allocation.calculatedIof(), allocation.taxTreatmentCode(), allocation.taxCollectionMode(),
                        Timestamp.from(createdAt));
            }
            recordAudit(owner.getId(), eventId, "PORTFOLIO_PROCESSED",
                    "Bond payment allocated to portfolio " + portfolioId,
                    null,
                    "{\"portfolioId\":\"" + portfolioId
                            + "\",\"eligibleQuantity\":\"" + eligibleQuantity.toPlainString()
                            + "\",\"interestAmount\":\"" + portfolioInterest.toPlainString()
                            + "\",\"principalAmortized\":\"" + portfolioPrincipalAmortized.toPlainString()
                            + "\",\"principalRedeemed\":\"" + portfolioPrincipalRedeemed.toPlainString()
                            + "\",\"calculatedIr\":\"" + portfolioIr.toPlainString()
                            + "\",\"calculatedIof\":\"" + portfolioIof.toPlainString() + "\"}");
            processedPortfolios++;
        }
        if (processedPortfolios == 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "No eligible bond lots were held on the payment date");
        }
        recordAudit(owner.getId(), eventId, "CREATED", null, null,
                eventState(request, interestPu, amortizedPu, maturityPu, totalPu, interestReincorporated, taxRegime, fxRateToBrl, fxRateSource));
        return detail(owner, eventId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(User owner) {
        return jdbc.queryForList("""
                SELECT e.id, e.instrument_id AS "instrumentId", i.code AS "bondCode", i.name AS "bondName",
                       i.maturity_date AS "maturityDate", e.bond_coupon_id AS "couponId",
                       e.event_type AS "eventType", e.nickname, e.payment_date AS "paymentDate",
                       e.currency, e.interest_pu AS "interestPu", e.amortized_pu AS "amortizedPu",
                       e.maturity_pu AS "maturityPu", e.total_pu AS "totalPu",
                       e.interest_reincorporated AS "interestReincorporated", e.tax_regime AS "taxRegime",
                       e.fx_rate_to_brl AS "fxRateToBrl", e.fx_rate_source AS "fxRateSource",
                       COUNT(p.id) AS "portfoliosAffected",
                       COALESCE(SUM(p.eligible_quantity), 0) AS "eligibleQuantity",
                       COALESCE(SUM(p.gross_cash_amount), 0) AS "grossCashAmount",
                       COALESCE(SUM(p.calculated_ir), 0) AS "calculatedIr",
                       COALESCE(SUM(p.calculated_iof), 0) AS "calculatedIof",
                       COALESCE(SUM(COALESCE(p.actual_ir, p.calculated_ir)), 0) AS "actualOrCalculatedIr",
                       COALESCE(SUM(COALESCE(p.actual_iof, p.calculated_iof)), 0) AS "actualOrCalculatedIof"
                  FROM public.bond_payment_events e
                  JOIN public.investment_instruments i ON i.id = e.instrument_id
                  LEFT JOIN public.bond_payment_event_portfolios p ON p.event_id = e.id
                 WHERE e.owner_id = ?
                 GROUP BY e.id, i.code, i.name, i.maturity_date
                 ORDER BY e.payment_date DESC, e.created_at DESC
                """, owner.getId());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(User owner, UUID eventId) {
        List<Map<String, Object>> events = jdbc.queryForList("""
                SELECT e.id, e.instrument_id AS "instrumentId", i.code AS "bondCode", i.name AS "bondName",
                       i.maturity_date AS "maturityDate", e.bond_coupon_id AS "couponId",
                       e.event_type AS "eventType", e.nickname, e.payment_date AS "paymentDate",
                       e.currency, e.interest_pu AS "interestPu", e.amortized_pu AS "amortizedPu",
                       e.maturity_pu AS "maturityPu", e.total_pu AS "totalPu",
                       e.interest_reincorporated AS "interestReincorporated", e.tax_regime AS "taxRegime",
                       e.fx_rate_to_brl AS "fxRateToBrl", e.fx_rate_source AS "fxRateSource",
                       e.created_at AS "createdAt"
                  FROM public.bond_payment_events e
                  JOIN public.investment_instruments i ON i.id = e.instrument_id
                 WHERE e.id = ? AND e.owner_id = ?
                """, eventId, owner.getId());
        if (events.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bond payment event was not found");
        Map<String, Object> result = new java.util.LinkedHashMap<>(events.getFirst());
        result.put("portfolios", jdbc.queryForList("""
                SELECT p.id, p.portfolio_id AS "portfolioId", pf.name AS "portfolioName",
                       p.eligible_quantity AS "eligibleQuantity", p.interest_amount AS "interestAmount",
                       p.principal_amortized_amount AS "principalAmortizedAmount",
                       p.principal_redeemed_amount AS "principalRedeemedAmount",
                       p.realized_loss AS "realizedLoss", p.gross_cash_amount AS "grossCashAmount",
                       p.calculated_ir AS "calculatedIr", p.calculated_iof AS "calculatedIof",
                       p.actual_ir AS "actualIr", p.actual_iof AS "actualIof",
                       p.net_cash_amount AS "netCashAmount", p.tax_treatment_code AS "taxTreatmentCode",
                       p.tax_collection_mode AS "taxCollectionMode", p.investor_tax_profile_snapshot AS "investorTaxProfileSnapshot",
                       p.quantity_before AS "quantityBefore",
                       p.quantity_after AS "quantityAfter", p.cost_basis_before AS "costBasisBefore",
                       p.cost_basis_after AS "costBasisAfter", p.interest_cash_entry_id AS "interestCashEntryId",
                       p.principal_cash_entry_id AS "principalCashEntryId", p.tax_cash_entry_id AS "taxCashEntryId",
                       p.tax_source AS "taxSource", p.tax_reason AS "taxReason",
                       p.tax_evidence_reference AS "taxEvidenceReference", p.tax_recorded_at AS "taxRecordedAt"
                  FROM public.bond_payment_event_portfolios p
                  JOIN public.portfolios pf ON pf.id = p.portfolio_id
                 WHERE p.event_id = ? AND p.owner_id = ?
                 ORDER BY pf.name
                """, eventId, owner.getId()));
        result.put("lotAllocations", jdbc.queryForList("""
                SELECT a.id, a.portfolio_id AS "portfolioId", pf.name AS "portfolioName",
                       a.lot_before_id AS "lotBeforeId", a.lot_after_id AS "lotAfterId",
                       a.eligible_quantity AS "eligibleQuantity", a.interest_amount AS "interestAmount",
                       a.principal_amortized_amount AS "principalAmortizedAmount",
                       a.principal_redeemed_amount AS "principalRedeemedAmount", a.realized_loss AS "realizedLoss",
                       a.quantity_before AS "quantityBefore", a.quantity_after AS "quantityAfter",
                       a.cost_basis_before AS "costBasisBefore", a.cost_basis_after AS "costBasisAfter",
                       a.holding_days AS "holdingDays", a.income_tax_rate AS "incomeTaxRate",
                       a.iof_rate AS "iofRate", a.calculated_ir AS "calculatedIr",
                       a.calculated_iof AS "calculatedIof"
                  FROM public.bond_payment_event_lot_allocations a
                  JOIN public.portfolios pf ON pf.id = a.portfolio_id
                 WHERE a.event_id = ? AND a.owner_id = ?
                 ORDER BY pf.name, a.lot_before_id
                """, eventId, owner.getId()));
        result.put("auditHistory", jdbc.queryForList("""
                SELECT id, action, actor_id AS "actorId", reason, before_state AS "beforeState",
                       after_state AS "afterState", created_at AS "createdAt"
                  FROM public.bond_payment_event_audit_history
                 WHERE event_id = ? AND owner_id = ?
                 ORDER BY created_at, id
                """, eventId, owner.getId()));
        result.put("taxAuditHistory", jdbc.queryForList("""
                SELECT id, portfolio_id AS "portfolioId", actor_id AS "actorId",
                       source_type AS "sourceType", reason, evidence_reference AS "evidenceReference",
                       before_state AS "beforeState", after_state AS "afterState", created_at AS "createdAt"
                  FROM public.bond_payment_event_tax_audit_history
                 WHERE event_id = ? AND owner_id = ?
                 ORDER BY created_at, id
                """, eventId, owner.getId()));
        return result;
    }

    @Transactional
    public Map<String, Object> updateActualTax(
            User owner, UUID eventId, UUID portfolioId, UpdateBondPaymentActualTaxRequest request) {
        if (request == null || request.actualIr() == null || request.actualIof() == null
                || request.sourceType() == null || request.sourceType().isBlank()
                || request.reason() == null || request.reason().isBlank()) {
            throw new IllegalArgumentException("Actual IR, IOF, source and reason are required");
        }
        String source = request.sourceType().trim().toUpperCase();
        if (!TAX_SOURCES.contains(source)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported actual tax source");
        }
        BigDecimal actualIr = request.actualIr().setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal actualIof = request.actualIof().setScale(SCALE, RoundingMode.HALF_UP);
        if (actualIr.signum() < 0 || actualIof.signum() < 0) {
            throw new IllegalArgumentException("Actual tax values cannot be negative");
        }

        List<Map<String, Object>> eventRows = jdbc.queryForList("""
                SELECT payment_date, currency, nickname, instrument_id
                  FROM public.bond_payment_events
                 WHERE id = ? AND owner_id = ?
                """, eventId, owner.getId());
        if (eventRows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bond payment event was not found");
        Map<String, Object> event = eventRows.getFirst();
        LocalDate paymentDate = asLocalDate(event.get("payment_date"));
        List<Map<String, Object>> allocations = jdbc.queryForList("""
                SELECT id, calculated_ir, calculated_iof, actual_ir, actual_iof,
                       tax_source, tax_reason, tax_evidence_reference,
                       interest_amount, gross_cash_amount, tax_cash_entry_id, tax_collection_mode
                  FROM public.bond_payment_event_portfolios
                 WHERE event_id = ? AND owner_id = ? AND portfolio_id = ?
                 FOR UPDATE
                """, eventId, owner.getId(), portfolioId);
        if (allocations.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bond payment portfolio allocation was not found");
        }
        Map<String, Object> allocation = allocations.getFirst();
        if (allocation.get("actual_ir") != null
                && ((BigDecimal) allocation.get("actual_ir")).compareTo(actualIr) == 0
                && ((BigDecimal) allocation.get("actual_iof")).compareTo(actualIof) == 0
                && source.equals(allocation.get("tax_source"))
                && request.reason().trim().equals(allocation.get("tax_reason"))
                && Objects.equals(request.evidenceReference(), allocation.get("tax_evidence_reference"))) {
            return detail(owner, eventId);
        }
        BigDecimal actualTotal = actualIr.add(actualIof).setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal taxableInterest = (BigDecimal) allocation.get("interest_amount");
        if (actualTotal.compareTo(taxableInterest) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Actual IR and IOF cannot exceed the event's taxable interest amount");
        }
        BigDecimal oldPostedTax = allocation.get("actual_ir") == null
                ? ((BigDecimal) allocation.get("calculated_ir")).add((BigDecimal) allocation.get("calculated_iof"))
                : ((BigDecimal) allocation.get("actual_ir")).add((BigDecimal) allocation.get("actual_iof"));
        UUID previousTaxEntryId = (UUID) allocation.get("tax_cash_entry_id");
        UUID reversalEntryId = null;
        if (previousTaxEntryId != null) {
            PortfolioCashLedgerEntryResponse reversal = cashLedger.reverseEntry(
                    portfolioId, previousTaxEntryId, owner.getId(),
                    new ReversePortfolioCashEntryRequest(paymentDate,
                            "Actual bond tax override: " + request.reason().trim()));
            reversalEntryId = reversal.id();
        }
        String collectionMode = (String) allocation.get("tax_collection_mode");
        boolean cashWithheld = !"ANNUAL_TAX_ESTIMATE".equals(collectionMode) && actualTotal.signum() > 0;
        UUID newTaxEntryId = cashWithheld ? createCashEntry(
                portfolioId, owner.getId(),
                instruments.findById((UUID) event.get("instrument_id")).orElseThrow(),
                paymentDate, PortfolioCashEntryType.TAX, actualTotal,
                "Actual bond tax - " + event.get("nickname"), eventId) : null;
        BigDecimal grossCash = (BigDecimal) allocation.get("gross_cash_amount");
        BigDecimal netCash = cashWithheld
                ? grossCash.subtract(actualTotal).setScale(SCALE, RoundingMode.HALF_UP)
                : grossCash;
        jdbc.update("""
                UPDATE public.bond_payment_event_portfolios
                   SET actual_ir = ?, actual_iof = ?, tax_source = ?, tax_reason = ?,
                       tax_evidence_reference = ?, tax_recorded_at = CURRENT_TIMESTAMP,
                       tax_cash_entry_id = ?, net_cash_amount = ?
                 WHERE id = ?
                """, actualIr, actualIof, source, request.reason().trim(),
                request.evidenceReference(), newTaxEntryId, netCash, allocation.get("id"));
        String beforeState = "{\"actualIr\":\"" + allocation.get("actual_ir")
                + "\",\"actualIof\":\"" + allocation.get("actual_iof")
                + "\",\"postedTax\":\"" + oldPostedTax.toPlainString()
                + "\",\"taxCashEntryId\":\"" + previousTaxEntryId
                + "\",\"reversalEntryId\":\"" + reversalEntryId + "\"}";
        String afterState = "{\"actualIr\":\"" + actualIr.toPlainString()
                + "\",\"actualIof\":\"" + actualIof.toPlainString()
                + "\",\"taxSource\":\"" + source
                + "\",\"taxReason\":\"" + escapeJson(request.reason().trim())
                + "\",\"evidenceReference\":\"" + escapeJson(request.evidenceReference())
                + "\",\"taxCashEntryId\":\"" + newTaxEntryId
                + "\",\"reversalEntryId\":\"" + reversalEntryId + "\"}";
        jdbc.update("""
                INSERT INTO public.bond_payment_event_tax_audit_history (
                    id, owner_id, event_id, portfolio_id, actor_id, source_type,
                    reason, evidence_reference, before_state, after_state, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), CURRENT_TIMESTAMP)
                """, UUID.randomUUID(), owner.getId(), eventId, portfolioId, owner.getId(),
                source, request.reason().trim(), request.evidenceReference(), beforeState, afterState);
        recordAudit(owner.getId(), eventId, "ACTUAL_TAX_RECORDED",
                "Actual bond taxes recorded for portfolio " + portfolioId, beforeState, afterState);
        return detail(owner, eventId);
    }

    private BondTerms loadBondTerms(UUID instrumentId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT code, maturity_date, issue_date, accrual_start_date,
                       issuer_country_code, bond_category, brazilian_tax_incentive
                  FROM public.bonds
                 WHERE instrument_id = ?
                """, instrumentId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Bond master data was not found");
        Map<String, Object> row = rows.getFirst();
        return new BondTerms((String) row.get("code"), asLocalDate(row.get("maturity_date")),
                asNullableLocalDate(row.get("issue_date")), asNullableLocalDate(row.get("accrual_start_date")),
                (String) row.get("issuer_country_code"), (String) row.get("bond_category"),
                (String) row.get("brazilian_tax_incentive"));
    }

    private CouponTerms resolveCoupon(UUID instrumentId, UUID couponId, LocalDate paymentDate) {
        if (couponId == null) return null;
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT cs.payment_date, cs.interest_reincorporated
                  FROM public.bond_coupon_schedule cs
                  JOIN public.bonds b ON b.code = cs.code AND b.maturity_date = cs.maturity_date
                 WHERE cs.id = ? AND b.instrument_id = ?
                """, couponId, instrumentId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Selected coupon schedule entry does not belong to this bond");
        }
        Map<String, Object> row = rows.getFirst();
        LocalDate scheduledDate = asLocalDate(row.get("payment_date"));
        if (paymentDate.isBefore(scheduledDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Actual payment date cannot precede the scheduled coupon date");
        }
        return new CouponTerms(scheduledDate, Boolean.TRUE.equals(row.get("interest_reincorporated")));
    }

    private HistoricalLotState historicalState(InvestmentLot lot, LocalDate paymentDate) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT COALESCE(SUM(a.quantity), 0) AS allocated_quantity,
                       COALESCE(SUM(a.allocated_cost_basis), 0) AS allocated_cost_basis
                  FROM public.investment_lot_allocations a
                  JOIN public.investment_transactions tx ON tx.id = a.investment_transaction_id
                 WHERE a.investment_lot_id = ? AND tx.status = 'CONFIRMED'
                   AND tx.trade_date <= ?
                """, lot.getId(), paymentDate);
        BigDecimal allocatedQuantity = (BigDecimal) rows.getFirst().get("allocated_quantity");
        BigDecimal allocatedCost = (BigDecimal) rows.getFirst().get("allocated_cost_basis");
        BigDecimal quantity = lot.getQuantityOriginal().subtract(allocatedQuantity)
                .max(BigDecimal.ZERO).setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal costBasis = lot.getOriginalCostBasis().subtract(allocatedCost)
                .max(BigDecimal.ZERO).setScale(SCALE, RoundingMode.HALF_UP);
        return new HistoricalLotState(quantity, costBasis);
    }

    TaxTreatment resolveTaxTreatment(
            Investor investor, BondTerms bond, String legacyRegime, LocalDate paymentDate,
            CreateBondPaymentEventRequest.EventType eventType) {
        if (investor == null) {
            return new TaxTreatment("LEGACY_" + legacyRegime, "WITHHELD_AT_SOURCE",
                    legacyRegime.equals("EXEMPT") ? "EXEMPT" : legacyRegime);
        }
        if (investor.getTaxProfileEffectiveFrom() == null
                || investor.getTaxProfileEffectiveFrom().isAfter(paymentDate)) {
            return new TaxTreatment("TAX_PROFILE_NOT_EFFECTIVE_ON_EVENT_DATE",
                    "FOREIGN_WITHHOLDING_REVIEW", "REVIEW");
        }
        if (investor.isTaxTreatyBenefitClaimed()) {
            return new TaxTreatment("TAX_TREATY_BENEFIT_REQUIRES_DOCUMENT_REVIEW",
                    "FOREIGN_WITHHOLDING_REVIEW", "REVIEW");
        }
        boolean brazilResident = "BRAZIL_RESIDENT".equals(investor.getTaxResidencyStatus())
                && "BR".equals(investor.getTaxResidenceCountryCode());
        boolean brazilSource = "BR".equals(bond.issuerCountryCode());
        boolean incentivizedDebenture = "LAW_12431_DEBENTURE".equals(bond.brazilianTaxIncentive());

        if (brazilResident) {
            if (investor.getType() == InvestorType.INSTITUTIONAL) {
                return new TaxTreatment("BRAZILIAN_INSTITUTIONAL_TAX_REVIEW",
                        "FOREIGN_WITHHOLDING_REVIEW", "REVIEW");
            }
            if (!brazilSource) {
                if (eventType == CreateBondPaymentEventRequest.EventType.MATURITY) {
                    return new TaxTreatment("BRAZIL_RESIDENT_FOREIGN_BOND_MATURITY_FX_BASIS_REVIEW",
                            "ANNUAL_TAX_ESTIMATE", "REVIEW");
                }
                if (eventType == CreateBondPaymentEventRequest.EventType.AMORTIZATION) {
                    return new TaxTreatment("BRAZIL_RESIDENT_FOREIGN_BOND_INTEREST_15_PRINCIPAL_FX_REVIEW",
                            "ANNUAL_TAX_ESTIMATE", "FLAT_15");
                }
                return new TaxTreatment("BRAZIL_RESIDENT_FOREIGN_BOND_LAW_14754_15",
                        "ANNUAL_TAX_ESTIMATE", "FLAT_15");
            }
            if (incentivizedDebenture) {
                return new TaxTreatment("BRAZILIAN_INCENTIVIZED_DEBENTURE_IR_EXEMPT",
                        "WITHHELD_AT_SOURCE", "INCOME_TAX_EXEMPT");
            }
            return new TaxTreatment("BRAZIL_RESIDENT_DOMESTIC_FIXED_INCOME_REGRESSIVE",
                    "WITHHELD_AT_SOURCE", STANDARD_REGRESSIVE);
        }

        if (!"BRAZIL_NON_RESIDENT".equals(investor.getTaxResidencyStatus()) || !brazilSource) {
            return new TaxTreatment("FOREIGN_SOURCE_NON_RESIDENT_LOCAL_LAW_REVIEW",
                    "FOREIGN_WITHHOLDING_REVIEW", "REVIEW");
        }
        if (investor.getType() == InvestorType.INSTITUTIONAL) {
            return new TaxTreatment("NON_RESIDENT_LEGAL_ENTITY_TAX_REVIEW",
                    "FOREIGN_WITHHOLDING_REVIEW", "REVIEW");
        }
        if ("UNVERIFIED".equals(investor.getTaxJurisdictionStatus())
                || "FAVORED".equals(investor.getTaxJurisdictionStatus())) {
            return new TaxTreatment("NON_RESIDENT_JURISDICTION_REQUIRES_SPECIFIC_REVIEW",
                    "FOREIGN_WITHHOLDING_REVIEW", "REVIEW");
        }
        if ("CMN_REGISTERED".equals(investor.getNonResidentRegime())) {
            if ("GOVERNMENT".equals(bond.bondCategory()) || incentivizedDebenture) {
                return new TaxTreatment("CMN_NON_RESIDENT_BRAZILIAN_IR_EXEMPT_BOND",
                        "EXEMPT", "EXEMPT");
            }
            return new TaxTreatment("CMN_NON_RESIDENT_BRAZILIAN_PRIVATE_BOND_15",
                    "WITHHELD_AT_SOURCE", "FLAT_15");
        }
        return new TaxTreatment("NON_RESIDENT_STANDARD_BRAZILIAN_FIXED_INCOME",
                "WITHHELD_AT_SOURCE", STANDARD_REGRESSIVE);
    }

    private TaxEstimate calculateTax(
            BigDecimal interestAmount, long holdingDays, TaxTreatment treatment, BigDecimal fxRateToBrl,
            boolean incomeTaxEnabled, boolean iofEnabled) {
        if ("REVIEW".equals(treatment.calculationRegime()) || "EXEMPT".equals(treatment.calculationRegime())) {
            return new TaxEstimate(ZERO, ZERO, ZERO, ZERO);
        }
        if ("FLAT_15".equals(treatment.calculationRegime())) {
            BigDecimal rate = new BigDecimal("0.15");
            BigDecimal taxBase = "ANNUAL_TAX_ESTIMATE".equals(treatment.collectionMode())
                    ? interestAmount.multiply(fxRateToBrl) : interestAmount;
            BigDecimal tax = incomeTaxEnabled
                    ? taxBase.multiply(rate).setScale(SCALE, RoundingMode.HALF_UP) : ZERO;
            return new TaxEstimate(incomeTaxEnabled ? rate : ZERO, ZERO, tax, ZERO);
        }
        BigDecimal incomeTaxRate = "INCOME_TAX_EXEMPT".equals(treatment.calculationRegime())
                ? ZERO : BrazilianInvestmentTaxRates.fixedIncomeIncomeTaxRate(holdingDays);
        BigDecimal iofRate = !iofEnabled || "EXEMPT".equals(treatment.calculationRegime())
                ? ZERO : BrazilianInvestmentTaxRates.iofRate(holdingDays);
        BigDecimal iof = !iofEnabled || interestAmount.signum() == 0
                ? ZERO : BrazilianInvestmentTaxRates.calculateIof(interestAmount, holdingDays);
        BigDecimal incomeTax = !incomeTaxEnabled ? ZERO : interestAmount.subtract(iof).max(BigDecimal.ZERO)
                .multiply(incomeTaxRate).setScale(SCALE, RoundingMode.HALF_UP);
        if (!incomeTaxEnabled) incomeTaxRate = ZERO;
        return new TaxEstimate(incomeTaxRate, iofRate, incomeTax, iof);
    }

    private String taxProfileSnapshot(Investor investor, UUID taxSettingsId, boolean incomeTaxEnabled, boolean iofEnabled) {
        if (investor == null) return "{}";
        return "{\"investorType\":\"" + investor.getType()
                + "\",\"nationalityCountryCode\":\"" + escapeJson(investor.getNationalityCountryCode())
                + "\",\"taxResidenceCountryCode\":\"" + escapeJson(investor.getTaxResidenceCountryCode())
                + "\",\"taxResidencyStatus\":\"" + escapeJson(investor.getTaxResidencyStatus())
                + "\",\"taxJurisdictionStatus\":\"" + escapeJson(investor.getTaxJurisdictionStatus())
                + "\",\"nonResidentRegime\":\"" + escapeJson(investor.getNonResidentRegime())
                + "\",\"legalEntityType\":\"" + escapeJson(investor.getLegalEntityType())
                + "\",\"brazilianTaxRegime\":\"" + escapeJson(investor.getBrazilianTaxRegime())
                + "\",\"taxTreatyBenefitClaimed\":" + investor.isTaxTreatyBenefitClaimed()
                + ",\"brazilianRegistrationReference\":\"" + escapeJson(investor.getBrazilianRegistrationReference())
                + "\",\"taxDocumentationReference\":\"" + escapeJson(investor.getTaxDocumentationReference())
                + "\",\"investorTaxSettingsId\":" + (taxSettingsId == null ? "null" : "\"" + taxSettingsId + "\"")
                + ",\"incomeTaxEnabled\":" + incomeTaxEnabled
                + ",\"iofEnabled\":" + iofEnabled
                + ",\"taxProfileEffectiveFrom\":\"" + investor.getTaxProfileEffectiveFrom() + "\"}";
    }

    private UUID createCashEntry(
            UUID portfolioId, UUID ownerId, InvestmentInstrument instrument, LocalDate paymentDate,
            PortfolioCashEntryType type, BigDecimal amount, String description, UUID eventId) {
        if (amount == null || amount.signum() <= 0) return null;
        PortfolioCashLedgerEntryResponse entry = cashLedger.createEntry(
                portfolioId, ownerId,
                new CreatePortfolioCashEntryRequest(
                        type, paymentDate, instrument.getCurrency(), amount.setScale(SCALE, RoundingMode.HALF_UP),
                        description, "Bond payment event " + eventId, instrument.getId(), null, null));
        return entry.id();
    }

    private boolean hasLaterSales(UUID ownerId, UUID portfolioId, UUID instrumentId, LocalDate paymentDate) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM public.investment_transactions
                     WHERE owner_id = ? AND portfolio_id = ? AND instrument_id = ?
                       AND status = 'CONFIRMED' AND side = 'SELL' AND trade_date > ?
                )
                """, Boolean.class, ownerId, portfolioId, instrumentId, paymentDate));
    }

    private void validateChronology(UUID ownerId, UUID instrumentId, LocalDate paymentDate) {
        boolean laterEvent = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM public.bond_payment_events
                     WHERE owner_id = ? AND instrument_id = ? AND payment_date > ?
                )
                """, Boolean.class, ownerId, instrumentId, paymentDate));
        if (laterEvent) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bond payment events must be registered in chronological payment-date order");
        }
    }

    private void recordAudit(
            UUID ownerId, UUID eventId, String action, String reason, String beforeState, String afterState) {
        jdbc.update("""
                INSERT INTO public.bond_payment_event_audit_history (
                    id, owner_id, event_id, action, actor_id, reason,
                    before_state, after_state, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), CURRENT_TIMESTAMP)
                """, UUID.randomUUID(), ownerId, eventId, action, ownerId, reason, beforeState, afterState);
    }

    private String eventState(
            CreateBondPaymentEventRequest request, BigDecimal interestPu, BigDecimal amortizedPu,
            BigDecimal maturityPu, BigDecimal totalPu, boolean interestReincorporated,
            String taxRegime, BigDecimal fxRateToBrl, String fxRateSource) {
        return "{\"instrumentId\":\"" + request.instrumentId()
                + "\",\"couponId\":\"" + request.couponId()
                + "\",\"eventType\":\"" + request.eventType()
                + "\",\"nickname\":\"" + escapeJson(request.nickname().trim())
                + "\",\"paymentDate\":\"" + request.paymentDate()
                + "\",\"interestPu\":\"" + interestPu.toPlainString()
                + "\",\"amortizedPu\":\"" + amortizedPu.toPlainString()
                + "\",\"maturityPu\":\"" + maturityPu.toPlainString()
                + "\",\"totalPu\":\"" + totalPu.toPlainString()
                + "\",\"interestReincorporated\":" + interestReincorporated
                + ",\"taxRegime\":\"" + taxRegime + "\""
                + ",\"fxRateToBrl\":\"" + fxRateToBrl.toPlainString()
                + "\",\"fxRateSource\":\"" + escapeJson(fxRateSource) + "\"}";
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private void validateIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.length() > 120) {
            throw new IllegalArgumentException("Idempotency-Key header is required and must contain at most 120 characters");
        }
    }

    private BigDecimal normalizeOptionalPu(BigDecimal value) {
        if (value == null) return ZERO;
        if (value.signum() < 0) throw new IllegalArgumentException("PU values cannot be negative");
        return value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    private BigDecimal nullablePu(BigDecimal value) {
        return value.signum() == 0 ? null : value;
    }

    private BigDecimal sumCurrentQuantity(List<InvestmentLot> activeLots) {
        return activeLots.stream()
                .filter(lot -> lot.getOrigin() != InvestmentLotOrigin.SHORT_OPENING)
                .map(InvestmentLot::getQuantityRemaining)
                .reduce(ZERO, BigDecimal::add)
                .setScale(SCALE, RoundingMode.HALF_UP);
    }

    private BigDecimal sumCurrentCostBasis(List<InvestmentLot> activeLots) {
        return activeLots.stream()
                .filter(lot -> lot.getOrigin() != InvestmentLotOrigin.SHORT_OPENING)
                .map(InvestmentLot::getRemainingCostBasis)
                .reduce(ZERO, BigDecimal::add)
                .setScale(SCALE, RoundingMode.HALF_UP);
    }

    private LocalDate asLocalDate(Object value) {
        if (value instanceof LocalDate date) return date;
        if (value instanceof java.sql.Date date) return date.toLocalDate();
        throw new IllegalStateException("Expected a SQL date value");
    }

    private LocalDate asNullableLocalDate(Object value) {
        return value == null ? null : asLocalDate(value);
    }

    private String escapeJson(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", " ").replace("\r", " ");
    }

    record BondTerms(String code, LocalDate maturityDate, LocalDate issueDate, LocalDate accrualStartDate,
            String issuerCountryCode, String bondCategory, String brazilianTaxIncentive) {}
    private record CouponTerms(LocalDate scheduledDate, boolean interestReincorporated) {}
    private record HistoricalLotState(BigDecimal quantity, BigDecimal costBasis) {}
    private record TaxEstimate(BigDecimal incomeTaxRate, BigDecimal iofRate, BigDecimal incomeTax, BigDecimal iof) {}
    record TaxTreatment(String code, String collectionMode, String calculationRegime) {}
    private record LotPaymentAllocation(
            InvestmentLot beforeLot, InvestmentLot afterLot, BigDecimal eligibleQuantity,
            BigDecimal interestAmount, BigDecimal principalAmortizedAmount,
            BigDecimal principalRedeemedAmount, BigDecimal realizedLoss,
            BigDecimal quantityAfter, BigDecimal costBasisBefore, BigDecimal costBasisAfter,
            int holdingDays, BigDecimal incomeTaxRate, BigDecimal iofRate,
            BigDecimal calculatedIr, BigDecimal calculatedIof,
            String taxTreatmentCode, String taxCollectionMode) {}
}
