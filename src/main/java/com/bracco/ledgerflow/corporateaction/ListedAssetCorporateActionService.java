package com.bracco.ledgerflow.corporateaction;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotOrigin;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.InvestmentTransactionResult;
import com.bracco.ledgerflow.investment.InvestmentTransactionService;
import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioCashEntryType;
import com.bracco.ledgerflow.portfolio.dto.PortfolioCashLedgerEntryResponse;
import com.bracco.ledgerflow.portfolio.PortfolioCashLedgerService;
import com.bracco.ledgerflow.portfolio.PortfolioPosition;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.portfolio.PortfolioStatus;
import com.bracco.ledgerflow.user.User;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ListedAssetCorporateActionService {

    private static final int SCALE = 8;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);

    private final JdbcTemplate jdbc;
    private final InvestmentInstrumentRepository instruments;
    private final PortfolioRepository portfolios;
    private final InvestmentLotRepository lots;
    private final PortfolioPositionRepository positions;
    private final PortfolioCashLedgerService cashLedger;
    private final InvestmentTransactionService investmentTransactions;

    public ListedAssetCorporateActionService(
            JdbcTemplate jdbc,
            InvestmentInstrumentRepository instruments,
            PortfolioRepository portfolios,
            InvestmentLotRepository lots,
            PortfolioPositionRepository positions,
            PortfolioCashLedgerService cashLedger,
            InvestmentTransactionService investmentTransactions) {
        this.jdbc = jdbc;
        this.instruments = instruments;
        this.portfolios = portfolios;
        this.lots = lots;
        this.positions = positions;
        this.cashLedger = cashLedger;
        this.investmentTransactions = investmentTransactions;
    }

    @Transactional
    public Map<String, Object> create(User owner, CreateListedAssetCorporateActionRequest request, String idempotencyKey) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("An authenticated owner is required");
        }
        validateIdempotencyKey(idempotencyKey);
        validateRequest(request);

        InvestmentInstrument instrument = instruments.findById(request.instrumentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Listed asset was not found"));
        if (!isListedAsset(instrument.getAssetClass())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Corporate actions are supported only for equities, ETFs and real estate funds");
        }
        String currency = normalizeCurrency(request.currency());
        if (!currency.equals(instrument.getCurrency())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Corporate action currency must match the instrument currency");
        }

        BigDecimal amountPerUnit = normalizeOptionalAmount(request.amountPerUnit(), "Amount per unit");
        BigDecimal interestPercent = normalizeOptionalPercent(request.interestPercent(), "Interest percentage");
        BigDecimal interestAmountPerUnit = amountPerUnit == null || interestPercent == null ? null
                : amountPerUnit.multiply(interestPercent).divide(new BigDecimal("100"), SCALE, RoundingMode.HALF_UP);
        BigDecimal taxPerUnit = request.taxPerUnit() == null ? ZERO : normalizeNonNegative(request.taxPerUnit(), "Tax per unit");
        BigDecimal quantityFactor = request.quantityFactor() == null
                ? null : request.quantityFactor().setScale(12, RoundingMode.HALF_UP);
        BigDecimal subscriptionPrice = normalizeOptionalAmount(
                request.subscriptionPricePerUnit(), "Subscription price per unit");

        validateEventValues(request, amountPerUnit, taxPerUnit, interestPercent, quantityFactor, subscriptionPrice);
        String fingerprint = fingerprint(request, currency, amountPerUnit, taxPerUnit, interestPercent, interestAmountPerUnit, quantityFactor, subscriptionPrice);
        List<Map<String, Object>> existing = jdbc.queryForList("""
                SELECT id, request_fingerprint
                  FROM public.listed_asset_corporate_actions
                 WHERE owner_id = ? AND idempotency_key = ?
                """, owner.getId(), idempotencyKey);
        if (!existing.isEmpty()) {
            if (!fingerprint.equals(existing.getFirst().get("request_fingerprint"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Idempotency key was already used with a different corporate action");
            }
            return detail(owner, (UUID) existing.getFirst().get("id"));
        }
        List<Map<String, Object>> identical = jdbc.queryForList("""
                SELECT id FROM public.listed_asset_corporate_actions
                 WHERE owner_id = ? AND request_fingerprint = ?
                """, owner.getId(), fingerprint);
        if (!identical.isEmpty()) {
            return detail(owner, (UUID) identical.getFirst().get("id"));
        }

        validateChronology(owner.getId(), instrument.getId(), request.exDate());
        UUID eventId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        jdbc.update("""
                INSERT INTO public.listed_asset_corporate_actions (
                    id, owner_id, instrument_id, event_type, nickname, announced_date,
                    date_com, ex_date, payment_date, currency, amount_per_unit, tax_per_unit,
                    interest_percent, interest_amount_per_unit, quantity_factor, subscription_price_per_unit, idempotency_key,
                    request_fingerprint, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                eventId, owner.getId(), instrument.getId(), request.eventType().name(),
                request.nickname().trim(), request.announcedDate(), request.dateCom(),
                request.exDate(), request.paymentDate(), currency, amountPerUnit, taxPerUnit,
                interestPercent, interestAmountPerUnit, quantityFactor, subscriptionPrice, idempotencyKey, fingerprint,
                java.sql.Timestamp.from(createdAt));

        List<UUID> portfolioIds = jdbc.queryForList("""
                SELECT DISTINCT portfolio_id
                  FROM public.investment_lots
                 WHERE owner_id = ? AND instrument_id = ?
                   AND superseded_at IS NULL AND acquisition_date <= ?
                 ORDER BY portfolio_id
                """, UUID.class, owner.getId(), instrument.getId(), request.dateCom());

        for (UUID portfolioId : portfolioIds) {
            Portfolio portfolio = portfolios.findByIdAndOwnerIdForUpdate(portfolioId, owner.getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Portfolio was not found"));
            if (portfolio.getStatus() != PortfolioStatus.ACTIVE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Corporate actions cannot be applied to archived portfolios");
            }

            List<InvestmentLot> activeLots = lots.findAllActiveForReprocessing(portfolioId, instrument.getId());
            if (activeLots.stream().anyMatch(lot -> lot.getOrigin() == InvestmentLotOrigin.SHORT_OPENING
                    && lot.getQuantityRemaining().signum() > 0)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Listed asset corporate actions for open short positions are not supported yet");
            }

            List<EligibleLot> eligibleLots = eligibleLots(activeLots, request.dateCom());
            BigDecimal eligibleQuantity = eligibleLots.stream()
                    .map(EligibleLot::quantity)
                    .reduce(ZERO, BigDecimal::add)
                    .setScale(SCALE, RoundingMode.HALF_UP);
            if (eligibleQuantity.signum() <= 0) {
                continue;
            }

            boolean positionChanging = isPositionChanging(request.eventType());
            if (positionChanging) {
                for (EligibleLot eligible : eligibleLots) {
                    if (hasLaterSale(eligible.lot().getId(), request.dateCom())) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "This historical corporate action has later sales. Reprocess the instrument transactions before applying it.");
                    }
                    if (eligible.quantity().compareTo(eligible.lot().getQuantityRemaining()) != 0) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "The lot has disposals after the entitlement date; the corporate action cannot be applied safely");
                    }
                }
            }

            PortfolioPosition position = positions.findByPortfolioIdAndInstrumentIdForUpdate(
                    portfolioId, instrument.getId()).orElse(null);
            if (position != null && position.getQuantity().signum() < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Listed asset corporate actions for short positions are not supported yet");
            }

            BigDecimal quantityBefore = position == null
                    ? activeLots.stream()
                        .filter(lot -> lot.getOrigin() != InvestmentLotOrigin.SHORT_OPENING)
                        .map(InvestmentLot::getQuantityRemaining).reduce(ZERO, BigDecimal::add)
                    : position.getQuantity();
            BigDecimal costBasisBefore = position == null
                    ? activeLots.stream()
                        .filter(lot -> lot.getOrigin() != InvestmentLotOrigin.SHORT_OPENING)
                        .map(InvestmentLot::getRemainingCostBasis).reduce(ZERO, BigDecimal::add)
                    : position.getCostBasis();

            BigDecimal grossAmount = ZERO;
            BigDecimal taxAmount = ZERO;
            BigDecimal rightsQuantity = ZERO;
            BigDecimal quantityDelta = ZERO;
            BigDecimal costBasisDelta = ZERO;
            List<InvestmentLot> supersededLots = new ArrayList<>();
            List<InvestmentLot> newLots = new ArrayList<>();
            List<LotAllocation> allocations = new ArrayList<>();

            for (EligibleLot eligible : eligibleLots) {
                InvestmentLot lot = eligible.lot();
                BigDecimal lotQuantity = eligible.quantity();
                BigDecimal lotGross = isCashEvent(request.eventType())
                        ? lotQuantity.multiply(amountPerUnit).setScale(SCALE, RoundingMode.HALF_UP) : ZERO;
                BigDecimal lotTax = isCashEvent(request.eventType())
                        ? lotQuantity.multiply(taxPerUnit).setScale(SCALE, RoundingMode.HALF_UP) : ZERO;
                BigDecimal quantityAfter = lot.getQuantityRemaining();
                BigDecimal costBasisAfter = lot.getRemainingCostBasis();
                InvestmentLot newLot = null;

                if (request.eventType() == EventType.SUBSCRIPTION_RIGHT) {
                    rightsQuantity = rightsQuantity.add(lotQuantity.multiply(quantityFactor))
                            .setScale(SCALE, RoundingMode.HALF_UP);
                } else if (isShareQuantityEvent(request.eventType())) {
                    quantityAfter = lot.getQuantityRemaining().multiply(quantityFactor)
                            .setScale(SCALE, RoundingMode.HALF_UP);
                    if (quantityAfter.signum() == 0) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Reverse split would leave no representable shares; register the fractional-share cash settlement first");
                    }
                    lot.supersede(createdAt);
                    supersededLots.add(lot);
                    if (quantityAfter.signum() > 0) {
                        newLot = lot.copyAfterCorporateAction(eventId, quantityAfter, lot.getRemainingCostBasis());
                        newLots.add(newLot);
                    }
                    quantityDelta = quantityDelta.add(quantityAfter.subtract(lot.getQuantityRemaining()))
                            .setScale(SCALE, RoundingMode.HALF_UP);
                } else if (request.eventType() == EventType.CAPITAL_REDUCTION) {
                    BigDecimal principalAmountPerUnit = amountPerUnit.subtract(
                            interestAmountPerUnit == null ? ZERO : interestAmountPerUnit)
                            .max(BigDecimal.ZERO).setScale(SCALE, RoundingMode.HALF_UP);
                    BigDecimal reduction = lotQuantity.multiply(principalAmountPerUnit)
                            .setScale(SCALE, RoundingMode.HALF_UP);
                    if (reduction.compareTo(lot.getRemainingCostBasis()) > 0) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Capital reduction exceeds the remaining acquisition cost of an eligible lot");
                    }
                    costBasisAfter = lot.getRemainingCostBasis().subtract(reduction).setScale(SCALE, RoundingMode.HALF_UP);
                    lot.supersede(createdAt);
                    supersededLots.add(lot);
                    newLot = lot.copyAfterCorporateAction(eventId, lot.getQuantityRemaining(), costBasisAfter);
                    newLots.add(newLot);
                    costBasisDelta = costBasisDelta.add(costBasisAfter.subtract(lot.getRemainingCostBasis()))
                            .setScale(SCALE, RoundingMode.HALF_UP);
                }

                grossAmount = grossAmount.add(lotGross).setScale(SCALE, RoundingMode.HALF_UP);
                taxAmount = taxAmount.add(lotTax).setScale(SCALE, RoundingMode.HALF_UP);
                allocations.add(new LotAllocation(
                        lot, newLot, lotQuantity, lotGross, lotTax,
                        lot.getQuantityRemaining(), quantityAfter,
                        lot.getRemainingCostBasis(), costBasisAfter));
            }

            if (taxAmount.compareTo(grossAmount) > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Tax charged per unit cannot exceed the gross event amount");
            }
            if (!supersededLots.isEmpty()) {
                lots.saveAllAndFlush(supersededLots);
                lots.saveAllAndFlush(newLots);
            }

            if (positionChanging) {
                if (position == null) {
                    position = new PortfolioPosition(portfolio, instrument, currency);
                    if (quantityBefore.signum() > 0) {
                        position.apply(InvestmentTransactionSide.BUY, quantityBefore,
                                costBasisBefore, eventId, createdAt);
                    }
                }
                position.applyCorporateAction(quantityDelta, costBasisDelta, eventId, createdAt);
                positions.saveAndFlush(position);
            }

            BigDecimal quantityAfter = position == null ? quantityBefore : position.getQuantity();
            BigDecimal costBasisAfter = position == null ? costBasisBefore : position.getCostBasis();
            UUID cashEntryId = null;
            UUID taxCashEntryId = null;

            if (isCashEvent(request.eventType())) {
                if (request.paymentDate() == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Payment date is required for cash corporate actions");
                }
                PortfolioCashEntryType cashType = request.eventType() == EventType.CAPITAL_REDUCTION
                        ? PortfolioCashEntryType.AMORTIZATION : PortfolioCashEntryType.DIVIDEND;
                PortfolioCashLedgerEntryResponse cashEntry = cashLedger.createEntry(
                        portfolioId, owner.getId(),
                        new CreatePortfolioCashEntryRequest(
                                cashType, request.paymentDate(), currency, grossAmount,
                                request.nickname().trim(),
                                "Listed asset corporate action " + eventId,
                                instrument.getId(), null, null));
                cashEntryId = cashEntry.id();
                if (taxAmount.signum() > 0) {
                    PortfolioCashLedgerEntryResponse taxEntry = cashLedger.createEntry(
                            portfolioId, owner.getId(),
                            new CreatePortfolioCashEntryRequest(
                                    PortfolioCashEntryType.TAX, request.paymentDate(), currency, taxAmount,
                                    "Tax - " + request.nickname().trim(),
                                    "Tax charged for listed asset corporate action " + eventId,
                                    instrument.getId(), null, null));
                    taxCashEntryId = taxEntry.id();
                }
            }

            UUID portfolioEventId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO public.listed_asset_corporate_action_portfolios (
                        id, event_id, owner_id, portfolio_id, eligible_quantity, rights_quantity,
                        gross_amount, tax_amount, net_amount, quantity_before, quantity_after,
                        cost_basis_before, cost_basis_after, cash_entry_id, tax_cash_entry_id, created_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    portfolioEventId, eventId, owner.getId(), portfolioId, eligibleQuantity,
                    rightsQuantity, grossAmount, taxAmount, grossAmount.subtract(taxAmount),
                    quantityBefore, quantityAfter, costBasisBefore, costBasisAfter,
                    cashEntryId, taxCashEntryId, java.sql.Timestamp.from(createdAt));

            for (LotAllocation allocation : allocations) {
                jdbc.update("""
                        INSERT INTO public.listed_asset_corporate_action_lot_allocations (
                            id, event_id, portfolio_id, lot_before_id, lot_after_id,
                            eligible_quantity, gross_amount, tax_amount, quantity_before,
                            quantity_after, cost_basis_before, cost_basis_after,
                            calculation_revision, created_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                        UUID.randomUUID(), eventId, portfolioId, allocation.before().getId(),
                        allocation.after() == null ? null : allocation.after().getId(),
                        allocation.eligibleQuantity(), allocation.grossAmount(), allocation.taxAmount(),
                        allocation.quantityBefore(), allocation.quantityAfter(),
                        allocation.costBasisBefore(), allocation.costBasisAfter(),
                        allocation.before().getCalculationRevision(), java.sql.Timestamp.from(createdAt));
            }

            recordAudit(owner.getId(), eventId, "PORTFOLIO_PROCESSED",
                    "Eligible quantity " + eligibleQuantity.toPlainString(),
                    null,
                    "{\"portfolioId\":\"" + portfolioId + "\",\"eligibleQuantity\":\""
                            + eligibleQuantity.toPlainString() + "\",\"grossAmount\":\""
                            + grossAmount.toPlainString() + "\",\"taxAmount\":\""
                            + taxAmount.toPlainString() + "\",\"quantityBefore\":\""
                            + quantityBefore.toPlainString() + "\",\"quantityAfter\":\""
                            + quantityAfter.toPlainString() + "\",\"costBasisBefore\":\""
                            + costBasisBefore.toPlainString() + "\",\"costBasisAfter\":\""
                            + costBasisAfter.toPlainString() + "\"}");
        }

        recordAudit(owner.getId(), eventId, "CREATED", "Corporate action registered",
                null, eventState(request, currency, amountPerUnit, taxPerUnit, interestPercent, interestAmountPerUnit, quantityFactor, subscriptionPrice));
        return detail(owner, eventId);
    }

    @Transactional
    public Map<String, Object> exerciseSubscriptionRights(
            User owner, UUID eventId, ExerciseSubscriptionRightsRequest request, String idempotencyKey) {
        if (owner == null || owner.getId() == null || eventId == null || request == null
                || request.portfolioId() == null || request.quantity() == null
                || request.tradeDate() == null || request.settlementDate() == null) {
            throw new IllegalArgumentException("Owner, event, portfolio, quantity and settlement dates are required");
        }
        validateIdempotencyKey(idempotencyKey);
        if (request.quantity().signum() <= 0 || (request.fees() != null && request.fees().signum() < 0)) {
            throw new IllegalArgumentException("Exercise quantity must be positive and fees cannot be negative");
        }
        if (request.settlementDate().isBefore(request.tradeDate())) {
            throw new IllegalArgumentException("Settlement date cannot be before trade date");
        }

        List<Map<String, Object>> eventRows = jdbc.queryForList("""
                SELECT instrument_id, event_type, nickname, ex_date, currency, subscription_price_per_unit
                  FROM public.listed_asset_corporate_actions
                 WHERE id = ? AND owner_id = ?
                """, eventId, owner.getId());
        if (eventRows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Subscription rights event was not found");
        }
        Map<String, Object> event = eventRows.getFirst();
        if (!EventType.SUBSCRIPTION_RIGHT.name().equals(event.get("event_type"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only subscription rights events can be exercised");
        }
        LocalDate exDate = ((java.sql.Date) event.get("ex_date")).toLocalDate();
        if (request.tradeDate().isBefore(exDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Subscription rights cannot be exercised before the event ex-date");
        }

        BigDecimal unitPrice = (BigDecimal) event.get("subscription_price_per_unit");
        BigDecimal quantity = request.quantity().setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal fees = request.fees() == null ? ZERO : request.fees().setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal grossAmount = quantity.multiply(unitPrice).setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal totalCost = grossAmount.add(fees).setScale(SCALE, RoundingMode.HALF_UP);
        String fingerprint = sha256(eventId + "|" + request.portfolioId() + "|" + quantity.toPlainString()
                + "|" + unitPrice.toPlainString() + "|" + fees.toPlainString()
                + "|" + request.tradeDate() + "|" + request.settlementDate());

        List<Map<String, Object>> existing = jdbc.queryForList("""
                SELECT id, request_fingerprint
                  FROM public.listed_asset_subscription_exercises
                 WHERE owner_id = ? AND idempotency_key = ?
                """, owner.getId(), idempotencyKey);
        if (!existing.isEmpty()) {
            if (!fingerprint.equals(existing.getFirst().get("request_fingerprint"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Idempotency key was already used with a different subscription exercise");
            }
            return detail(owner, eventId);
        }
        List<Map<String, Object>> identical = jdbc.queryForList("""
                SELECT id FROM public.listed_asset_subscription_exercises
                 WHERE owner_id = ? AND request_fingerprint = ?
                """, owner.getId(), fingerprint);
        if (!identical.isEmpty()) {
            return detail(owner, eventId);
        }

        List<Map<String, Object>> entitlementRows = jdbc.queryForList("""
                SELECT rights_quantity
                  FROM public.listed_asset_corporate_action_portfolios
                 WHERE event_id = ? AND owner_id = ? AND portfolio_id = ?
                """, eventId, owner.getId(), request.portfolioId());
        if (entitlementRows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "This portfolio has no subscription rights entitlement for the event");
        }
        BigDecimal entitlement = (BigDecimal) entitlementRows.getFirst().get("rights_quantity");
        BigDecimal alreadyExercised = jdbc.queryForObject("""
                SELECT COALESCE(SUM(quantity), 0)
                  FROM public.listed_asset_subscription_exercises
                 WHERE event_id = ? AND owner_id = ? AND portfolio_id = ?
                """, BigDecimal.class, eventId, owner.getId(), request.portfolioId());
        BigDecimal available = entitlement.subtract(alreadyExercised == null ? ZERO : alreadyExercised);
        if (quantity.compareTo(available) > 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Exercise quantity exceeds the remaining subscription rights entitlement");
        }

        Portfolio portfolio = portfolios.findByIdAndOwnerIdForUpdate(request.portfolioId(), owner.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Portfolio was not found"));
        if (portfolio.getStatus() != PortfolioStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Subscription rights cannot be exercised in an archived portfolio");
        }

        UUID instrumentId = (UUID) event.get("instrument_id");
        String transactionIdempotencyKey = "right-exercise-" + fingerprint.substring(0, 48);
        InvestmentTransactionResult transaction = investmentTransactions.create(
                request.portfolioId(), instrumentId, InvestmentTransactionSide.BUY,
                quantity, unitPrice, fees, request.tradeDate(), request.settlementDate(),
                owner, transactionIdempotencyKey);
        PortfolioCashLedgerEntryResponse cashEntry = cashLedger.createEntry(
                request.portfolioId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.ADJUSTMENT, request.settlementDate(),
                        (String) event.get("currency"), totalCost.negate(),
                        "Subscription exercise - " + event.get("nickname"),
                        "Exercise of listed asset subscription rights " + eventId
                                + "; investment transaction " + transaction.transaction().getId(),
                        instrumentId, null, null));

        UUID exerciseId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO public.listed_asset_subscription_exercises (
                    id, owner_id, event_id, portfolio_id, quantity, unit_price, gross_amount,
                    fees, investment_transaction_id, cash_entry_id, idempotency_key,
                    request_fingerprint, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, exerciseId, owner.getId(), eventId, request.portfolioId(),
                quantity, unitPrice, grossAmount, fees, transaction.transaction().getId(),
                cashEntry.id(), idempotencyKey, fingerprint);
        recordAudit(owner.getId(), eventId, "SUBSCRIPTION_EXERCISED",
                "Subscription rights exercised for portfolio " + request.portfolioId(),
                null,
                "{\"portfolioId\":\"" + request.portfolioId()
                        + "\",\"quantity\":\"" + quantity.toPlainString()
                        + "\",\"unitPrice\":\"" + unitPrice.toPlainString()
                        + "\",\"grossAmount\":\"" + grossAmount.toPlainString()
                        + "\",\"fees\":\"" + fees.toPlainString()
                        + "\",\"investmentTransactionId\":\"" + transaction.transaction().getId()
                        + "\",\"cashEntryId\":\"" + cashEntry.id() + "\"}");
        return detail(owner, eventId);
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(User owner) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("An authenticated owner is required");
        }
        return jdbc.queryForList("""
                SELECT e.id, e.instrument_id AS "instrumentId", i.code AS "instrumentCode",
                       i.name AS "instrumentName", e.event_type AS "eventType",
                       e.nickname, e.announced_date AS "announcedDate", e.date_com AS "dateCom",
                       e.ex_date AS "exDate", e.payment_date AS "paymentDate", e.currency,
                       e.amount_per_unit AS "amountPerUnit", e.tax_per_unit AS "taxPerUnit",
                       e.interest_percent AS "interestPercent", e.interest_amount_per_unit AS "interestAmountPerUnit",
                       e.quantity_factor AS "quantityFactor",
                       e.subscription_price_per_unit AS "subscriptionPricePerUnit",
                       COUNT(p.id) AS "portfoliosAffected",
                       COALESCE(SUM(p.eligible_quantity), 0) AS "eligibleQuantity",
                       COALESCE(SUM(p.rights_quantity), 0) AS "rightsQuantity",
                       COALESCE(SUM(p.gross_amount), 0) AS "grossAmount",
                       COALESCE(SUM(p.tax_amount), 0) AS "taxAmount"
                  FROM public.listed_asset_corporate_actions e
                  JOIN public.investment_instruments i ON i.id = e.instrument_id
                  LEFT JOIN public.listed_asset_corporate_action_portfolios p
                    ON p.event_id = e.id AND p.owner_id = e.owner_id
                 WHERE e.owner_id = ?
                 GROUP BY e.id, i.code, i.name
                 ORDER BY e.ex_date DESC, e.created_at DESC
                 LIMIT 500
                """, owner.getId());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(User owner, UUID eventId) {
        if (owner == null || owner.getId() == null || eventId == null) {
            throw new IllegalArgumentException("An authenticated owner and event are required");
        }
        List<Map<String, Object>> events = jdbc.queryForList("""
                SELECT e.id, e.instrument_id AS "instrumentId", i.code AS "instrumentCode",
                       i.name AS "instrumentName", e.event_type AS "eventType",
                       e.nickname, e.announced_date AS "announcedDate", e.date_com AS "dateCom",
                       e.ex_date AS "exDate", e.payment_date AS "paymentDate", e.currency,
                       e.amount_per_unit AS "amountPerUnit", e.tax_per_unit AS "taxPerUnit",
                       e.interest_percent AS "interestPercent", e.interest_amount_per_unit AS "interestAmountPerUnit",
                       e.quantity_factor AS "quantityFactor",
                       e.subscription_price_per_unit AS "subscriptionPricePerUnit",
                       e.created_at AS "createdAt"
                  FROM public.listed_asset_corporate_actions e
                  JOIN public.investment_instruments i ON i.id = e.instrument_id
                 WHERE e.id = ? AND e.owner_id = ?
                """, eventId, owner.getId());
        if (events.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Corporate action was not found");
        }
        Map<String, Object> result = new HashMap<>(events.getFirst());
        result.put("portfolios", jdbc.queryForList("""
                SELECT p.id, p.portfolio_id AS "portfolioId", pf.name AS "portfolioName",
                       p.eligible_quantity AS "eligibleQuantity", p.rights_quantity AS "rightsQuantity",
                       p.gross_amount AS "grossAmount", p.tax_amount AS "taxAmount",
                       p.net_amount AS "netAmount", p.quantity_before AS "quantityBefore",
                       p.quantity_after AS "quantityAfter", p.cost_basis_before AS "costBasisBefore",
                       p.cost_basis_after AS "costBasisAfter", p.cash_entry_id AS "cashEntryId",
                       p.tax_cash_entry_id AS "taxCashEntryId"
                  FROM public.listed_asset_corporate_action_portfolios p
                  JOIN public.portfolios pf ON pf.id = p.portfolio_id
                 WHERE p.event_id = ? AND p.owner_id = ?
                 ORDER BY pf.name
                """, eventId, owner.getId()));
        result.put("lotAllocations", jdbc.queryForList("""
                SELECT a.id, a.portfolio_id AS "portfolioId", pf.name AS "portfolioName",
                       a.lot_before_id AS "lotBeforeId", a.lot_after_id AS "lotAfterId",
                       a.eligible_quantity AS "eligibleQuantity", a.gross_amount AS "grossAmount",
                       a.tax_amount AS "taxAmount", a.quantity_before AS "quantityBefore",
                       a.quantity_after AS "quantityAfter", a.cost_basis_before AS "costBasisBefore",
                       a.cost_basis_after AS "costBasisAfter", a.calculation_revision AS "calculationRevision"
                  FROM public.listed_asset_corporate_action_lot_allocations a
                  JOIN public.portfolios pf ON pf.id = a.portfolio_id
                 WHERE a.event_id = ?
                 ORDER BY pf.name, a.id
                """, eventId));
        result.put("auditHistory", jdbc.queryForList("""
                SELECT action, actor_id AS "actorId", reason,
                       before_state AS "beforeState", after_state AS "afterState",
                       created_at AS "createdAt"
                  FROM public.listed_asset_corporate_action_audit_history
                 WHERE event_id = ? AND owner_id = ?
                 ORDER BY created_at, id
                """, eventId, owner.getId()));
        result.put("subscriptionExercises", jdbc.queryForList("""
                SELECT id, portfolio_id AS "portfolioId", quantity, unit_price AS "unitPrice",
                       gross_amount AS "grossAmount", fees,
                       investment_transaction_id AS "investmentTransactionId",
                       cash_entry_id AS "cashEntryId", created_at AS "createdAt"
                  FROM public.listed_asset_subscription_exercises
                 WHERE event_id = ? AND owner_id = ?
                 ORDER BY created_at
                """, eventId, owner.getId()));
        return result;
    }

    private List<EligibleLot> eligibleLots(List<InvestmentLot> activeLots, LocalDate dateCom) {
        List<EligibleLot> result = new ArrayList<>();
        for (InvestmentLot lot : activeLots) {
            if (lot.getOrigin() == InvestmentLotOrigin.SHORT_OPENING
                    || lot.getAcquisitionDate().isAfter(dateCom)) {
                continue;
            }
            BigDecimal allocated = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(a.quantity), 0)
                      FROM public.investment_lot_allocations a
                      JOIN public.investment_transactions tx
                        ON tx.id = a.investment_transaction_id
                     WHERE a.investment_lot_id = ? AND tx.trade_date <= ?
                    """, BigDecimal.class, lot.getId(), dateCom);
            BigDecimal eligible = lot.getQuantityOriginal()
                    .subtract(allocated == null ? BigDecimal.ZERO : allocated)
                    .setScale(SCALE, RoundingMode.HALF_UP);
            if (eligible.signum() > 0) {
                result.add(new EligibleLot(lot, eligible));
            }
        }
        return result;
    }

    private boolean hasLaterSale(UUID lotId, LocalDate dateCom) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                      FROM public.investment_lot_allocations a
                      JOIN public.investment_transactions tx
                        ON tx.id = a.investment_transaction_id
                     WHERE a.investment_lot_id = ?
                       AND tx.trade_date > ?
                       AND tx.side = 'SELL'
                       AND tx.status = 'CONFIRMED'
                )
                """, Boolean.class, lotId, dateCom);
        return Boolean.TRUE.equals(exists);
    }

    private void validateChronology(UUID ownerId, UUID instrumentId, LocalDate exDate) {
        Boolean laterAction = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                      FROM public.listed_asset_corporate_actions e
                      JOIN public.listed_asset_corporate_action_portfolios p ON p.event_id = e.id
                     WHERE e.owner_id = ? AND e.instrument_id = ?
                       AND e.ex_date > ?
                       AND e.event_type IN (
                           'BONUS_SHARES', 'SPLIT', 'REVERSE_SPLIT', 'CAPITAL_REDUCTION'
                       )
                )
                """, Boolean.class, ownerId, instrumentId, exDate);
        if (Boolean.TRUE.equals(laterAction)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Register listed asset corporate actions in chronological order; a later position-changing event already exists");
        }
    }

    private void validateRequest(CreateListedAssetCorporateActionRequest request) {
        if (request == null || request.instrumentId() == null || request.eventType() == null
                || request.nickname() == null || request.nickname().isBlank()
                || request.dateCom() == null || request.exDate() == null
                || request.currency() == null || request.currency().isBlank()) {
            throw new IllegalArgumentException("Instrument, event type, nickname, entitlement dates and currency are required");
        }
        if (!request.dateCom().isBefore(request.exDate())) {
            throw new IllegalArgumentException("Ex-date must be after the date-com");
        }
        if (request.announcedDate() != null && request.announcedDate().isAfter(request.dateCom())) {
            throw new IllegalArgumentException("Announcement date cannot be after the date-com");
        }
        if (request.paymentDate() != null && request.paymentDate().isBefore(request.exDate())) {
            throw new IllegalArgumentException("Payment date cannot be before the ex-date");
        }
        if (request.exDate().isAfter(LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")))) {
            throw new IllegalArgumentException("Corporate actions can be processed only after the ex-date");
        }
        if (request.nickname().trim().length() > 200) {
            throw new IllegalArgumentException("Event nickname cannot exceed 200 characters");
        }
    }

    private void validateEventValues(
            CreateListedAssetCorporateActionRequest request,
            BigDecimal amountPerUnit,
            BigDecimal taxPerUnit,
            BigDecimal interestPercent,
            BigDecimal quantityFactor,
            BigDecimal subscriptionPrice) {
        boolean cashEvent = isCashEvent(request.eventType());
        if (cashEvent) {
            if (amountPerUnit == null || amountPerUnit.signum() <= 0 || request.paymentDate() == null) {
                throw new IllegalArgumentException("Cash corporate actions require a positive amount per unit and payment date");
            }
            if (taxPerUnit.compareTo(amountPerUnit) > 0) {
                throw new IllegalArgumentException("Tax per unit cannot exceed gross amount per unit");
            }
            if (quantityFactor != null || subscriptionPrice != null) {
                throw new IllegalArgumentException("Cash corporate actions do not accept quantity factors or subscription prices");
            }
            if (interestPercent != null && (interestPercent.signum() < 0
                    || interestPercent.compareTo(new BigDecimal("100")) > 0)) {
                throw new IllegalArgumentException("Interest percentage must be between 0 and 100");
            }
        } else {
            if (interestPercent != null) {
                throw new IllegalArgumentException("Interest percentage is only valid for cash corporate actions");
            }
            if (taxPerUnit.signum() > 0 || amountPerUnit != null) {
                throw new IllegalArgumentException("Non-cash corporate actions cannot contain cash amount or tax per unit");
            }
            if (quantityFactor == null || quantityFactor.signum() <= 0) {
                throw new IllegalArgumentException("A positive quantity factor is required for this corporate action");
            }
        }
        if (request.eventType() != EventType.SUBSCRIPTION_RIGHT && subscriptionPrice != null) {
            throw new IllegalArgumentException("Subscription price is only valid for subscription rights");
        }
        if (request.eventType() == EventType.BONUS_SHARES || request.eventType() == EventType.SPLIT) {
            if (quantityFactor.compareTo(BigDecimal.ONE) <= 0) {
                throw new IllegalArgumentException("Bonus shares and stock splits require a quantity factor greater than one");
            }
        } else if (request.eventType() == EventType.REVERSE_SPLIT
                && quantityFactor.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("Reverse split requires a quantity factor below one");
        } else if (request.eventType() == EventType.SUBSCRIPTION_RIGHT) {
            if (subscriptionPrice == null || subscriptionPrice.signum() <= 0) {
                throw new IllegalArgumentException("Subscription rights require a positive subscription price per unit");
            }
        }
    }

    private boolean isCashEvent(EventType type) {
        return type == EventType.DIVIDEND || type == EventType.JCP
                || type == EventType.BONUS_CASH || type == EventType.CAPITAL_REDUCTION;
    }

    private boolean isPositionChanging(EventType type) {
        return type == EventType.BONUS_SHARES || type == EventType.SPLIT
                || type == EventType.REVERSE_SPLIT || type == EventType.CAPITAL_REDUCTION;
    }

    private boolean isShareQuantityEvent(EventType type) {
        return type == EventType.BONUS_SHARES || type == EventType.SPLIT || type == EventType.REVERSE_SPLIT;
    }

    private boolean isListedAsset(AssetClass assetClass) {
        return assetClass == AssetClass.EQUITY || assetClass == AssetClass.ETF
                || assetClass == AssetClass.REAL_ESTATE_FUND;
    }

    private String normalizeCurrency(String value) {
        String currency = value.trim().toUpperCase(Locale.ROOT);
        try {
            return Currency.getInstance(currency).getCurrencyCode();
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported ISO 4217 currency: " + currency, exception);
        }
    }

    private BigDecimal normalizeOptionalPercent(BigDecimal value, String label) {
        if (value == null) return null;
        if (value.signum() < 0 || value.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException(label + " must be between 0 and 100");
        }
        return value.setScale(6, RoundingMode.HALF_UP);
    }

    private BigDecimal normalizeOptionalAmount(BigDecimal value, String label) {
        if (value == null) return null;
        if (value.signum() <= 0) throw new IllegalArgumentException(label + " must be positive");
        return value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    private BigDecimal normalizeNonNegative(BigDecimal value, String label) {
        if (value == null || value.signum() < 0) throw new IllegalArgumentException(label + " cannot be negative");
        return value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    private void validateIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.length() > 120) {
            throw new IllegalArgumentException("Idempotency-Key header is required and cannot exceed 120 characters");
        }
    }

    private String fingerprint(
            CreateListedAssetCorporateActionRequest request,
            String currency,
            BigDecimal amountPerUnit,
            BigDecimal taxPerUnit,
            BigDecimal interestPercent,
            BigDecimal interestAmountPerUnit,
            BigDecimal quantityFactor,
            BigDecimal subscriptionPrice) {
        String value = String.join("|",
                request.instrumentId().toString(), request.eventType().name(), request.nickname().trim(),
                String.valueOf(request.announcedDate()), request.dateCom().toString(),
                request.exDate().toString(), String.valueOf(request.paymentDate()), currency,
                String.valueOf(amountPerUnit), taxPerUnit.toPlainString(),
                String.valueOf(interestPercent), String.valueOf(interestAmountPerUnit),
                String.valueOf(quantityFactor), String.valueOf(subscriptionPrice));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String eventState(
            CreateListedAssetCorporateActionRequest request,
            String currency,
            BigDecimal amountPerUnit,
            BigDecimal taxPerUnit,
            BigDecimal interestPercent,
            BigDecimal interestAmountPerUnit,
            BigDecimal quantityFactor,
            BigDecimal subscriptionPrice) {
        return "{\"instrumentId\":\"" + request.instrumentId()
                + "\",\"eventType\":\"" + request.eventType().name()
                + "\",\"nickname\":\"" + escapeJson(request.nickname().trim())
                + "\",\"announcedDate\":\"" + request.announcedDate()
                + "\",\"dateCom\":\"" + request.dateCom()
                + "\",\"exDate\":\"" + request.exDate()
                + "\",\"paymentDate\":\"" + request.paymentDate()
                + "\",\"currency\":\"" + currency
                + "\",\"amountPerUnit\":\"" + amountPerUnit
                + "\",\"taxPerUnit\":\"" + taxPerUnit
                + "\",\"interestPercent\":\"" + interestPercent
                + "\",\"interestAmountPerUnit\":\"" + interestAmountPerUnit
                + "\",\"quantityFactor\":\"" + quantityFactor
                + "\",\"subscriptionPricePerUnit\":\"" + subscriptionPrice + "\"}";
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    private void recordAudit(
            UUID ownerId, UUID eventId, String action, String reason, String beforeState, String afterState) {
        jdbc.update("""
                INSERT INTO public.listed_asset_corporate_action_audit_history (
                    id, owner_id, event_id, action, actor_id, reason, before_state, after_state, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), CURRENT_TIMESTAMP)
                """, UUID.randomUUID(), ownerId, eventId, action, ownerId, reason, beforeState, afterState);
    }

    private record EligibleLot(InvestmentLot lot, BigDecimal quantity) { }

    private record LotAllocation(
            InvestmentLot before, InvestmentLot after, BigDecimal eligibleQuantity,
            BigDecimal grossAmount, BigDecimal taxAmount, BigDecimal quantityBefore,
            BigDecimal quantityAfter, BigDecimal costBasisBefore, BigDecimal costBasisAfter) { }

    public enum EventType {
        DIVIDEND,
        JCP,
        BONUS_SHARES,
        BONUS_CASH,
        SUBSCRIPTION_RIGHT,
        SPLIT,
        REVERSE_SPLIT,
        CAPITAL_REDUCTION
    }
}
