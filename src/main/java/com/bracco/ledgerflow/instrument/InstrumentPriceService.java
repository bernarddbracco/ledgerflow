package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.instrument.dto.InstrumentPriceAuditEntryResponse;

import com.bracco.ledgerflow.outbox.OutboxEventService;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotPriceInvalidationService;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalDate;
import java.time.ZoneId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InstrumentPriceService {

    private static final int SCALE = 8;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final InstrumentPriceRepository priceRepository;
    private final OutboxEventService outboxEventService;
    private final JdbcTemplate jdbcTemplate;
    private final PortfolioSnapshotPriceInvalidationService snapshotInvalidations;

    @Autowired
    public InstrumentPriceService(
            InvestmentInstrumentRepository instrumentRepository,
            InstrumentPriceRepository priceRepository,
            OutboxEventService outboxEventService,
            JdbcTemplate jdbcTemplate,
            PortfolioSnapshotPriceInvalidationService snapshotInvalidations) {
        this.instrumentRepository = instrumentRepository;
        this.priceRepository = priceRepository;
        this.outboxEventService = outboxEventService;
        this.jdbcTemplate = jdbcTemplate;
        this.snapshotInvalidations = snapshotInvalidations;
    }

    public InstrumentPriceService(
            InvestmentInstrumentRepository instrumentRepository,
            InstrumentPriceRepository priceRepository,
            OutboxEventService outboxEventService,
            JdbcTemplate jdbcTemplate) {
        this(instrumentRepository, priceRepository, outboxEventService, jdbcTemplate, null);
    }

    /**
     * Compatibility entry point retained for existing internal callers.
     * New API requests must provide an explicit audit reason.
     */
    @Transactional
    public InstrumentPrice create(
            UUID instrumentId,
            BigDecimal price,
            String currency,
            String source,
            Instant effectiveAt) {
        return createManual(instrumentId, price, currency, source, PriceType.MANUAL,
                "Manual price entry through the legacy service method", effectiveAt);
    }

    @Transactional
    public InstrumentPrice createManual(
            UUID instrumentId,
            BigDecimal price,
            String currency,
            String source,
            PriceType priceType,
            String manualReason,
            Instant effectiveAt) {
        if (source == null || !"MANUAL".equalsIgnoreCase(source.trim())) {
            throw new IllegalArgumentException("Manual price entries must use source MANUAL");
        }
        if (manualReason == null || manualReason.isBlank() || manualReason.trim().length() > 500) {
            throw new IllegalArgumentException("A manual price reason is required and cannot exceed 500 characters");
        }
        return persistPrice(instrumentId, price, currency, "MANUAL", PriceOrigin.MANUAL,
                priceType == null ? PriceType.MANUAL : priceType, null, null,
                manualReason.trim(), effectiveAt, Instant.now());
    }

    /**
     * Shared ingestion entry point for trusted market-data adapters.
     * Provider adapters must supply the provider's observation timestamp and reference.
     */
    @Transactional
    public InstrumentPrice importProviderPrice(
            UUID instrumentId,
            BigDecimal price,
            String currency,
            String provider,
            String providerReference,
            PriceOrigin origin,
            PriceType priceType,
            String methodology,
            Instant effectiveAt,
            Instant observedAt) {
        if (origin != PriceOrigin.OFFICIAL_PROVIDER && origin != PriceOrigin.LICENSED_PROVIDER) {
            throw new IllegalArgumentException("Provider price origin must identify an official or licensed provider");
        }
        if (providerReference == null || providerReference.isBlank()
                || providerReference.trim().length() > 120) {
            throw new IllegalArgumentException("Provider reference is required and cannot exceed 120 characters");
        }
        if (priceType == null || priceType == PriceType.MANUAL) {
            throw new IllegalArgumentException("A provider price type is required");
        }
        if (methodology != null && methodology.length() > 100) {
            throw new IllegalArgumentException("Pricing methodology cannot exceed 100 characters");
        }
        return persistPrice(instrumentId, price, currency, provider, origin, priceType,
                providerReference.trim(), methodology, null, effectiveAt, observedAt);
    }

    /**
     * Persists a provider observation received through the Market Data event stream.
     * Revisions from the same provider supersede the previous active snapshot while
     * preserving the immutable audit trail. A manual or other-provider active price
     * is never silently overwritten.
     */
    @Transactional
    public InstrumentPrice projectProviderPrice(
            UUID instrumentId,
            BigDecimal price,
            String currency,
            String provider,
            String providerReference,
            PriceOrigin origin,
            PriceType priceType,
            String methodology,
            Instant effectiveAt,
            Instant observedAt) {
        if (origin != PriceOrigin.OFFICIAL_PROVIDER && origin != PriceOrigin.LICENSED_PROVIDER) {
            throw new IllegalArgumentException("Provider price origin must identify an official or licensed provider");
        }
        if (provider == null || provider.isBlank() || provider.trim().length() > 40) {
            throw new IllegalArgumentException("Provider source is required and cannot exceed 40 characters");
        }
        if (providerReference == null || providerReference.isBlank()
                || providerReference.trim().length() > 120) {
            throw new IllegalArgumentException("Provider reference is required and cannot exceed 120 characters");
        }
        if (priceType == null || priceType == PriceType.MANUAL) {
            throw new IllegalArgumentException("A provider price type is required");
        }
        if (price == null || price.signum() <= 0) {
            throw new IllegalArgumentException("Market price must be greater than zero");
        }
        if (effectiveAt == null || observedAt == null) {
            throw new IllegalArgumentException("Price effective and observation timestamps are required");
        }
        if (methodology != null && methodology.length() > 100) {
            throw new IllegalArgumentException("Pricing methodology cannot exceed 100 characters");
        }

        BigDecimal normalizedPrice;
        try {
            normalizedPrice = price.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Market price cannot have more than 8 decimal places");
        }

        InvestmentInstrument instrument = instrumentRepository.findByIdForUpdate(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        String normalizedCurrency = currency == null || currency.isBlank()
                ? instrument.getCurrency() : currency.trim().toUpperCase(Locale.ROOT);
        if (!instrument.getCurrency().equals(normalizedCurrency)) {
            throw new IllegalArgumentException("Price currency must match the instrument currency");
        }

        String normalizedProvider = provider.trim().toUpperCase(Locale.ROOT);
        var current = priceRepository.findActiveForInstrumentAndMarketDateForUpdate(instrumentId, effectiveAt);
        if (current.isPresent()) {
            InstrumentPrice previous = current.get();
            if (previous.getOrigin() == PriceOrigin.MANUAL
                    || !previous.getSource().equalsIgnoreCase(normalizedProvider)) {
                return previous;
            }
            if (previous.getPrice().compareTo(normalizedPrice) == 0
                    && previous.getPriceType() == priceType
                    && java.util.Objects.equals(previous.getProviderReference(), providerReference.trim())
                    && java.util.Objects.equals(previous.getMethodology(), methodology)) {
                return previous;
            }

            previous.markSuperseded();
            priceRepository.saveAndFlush(previous);
            InstrumentPrice replacement = priceRepository.saveAndFlush(new InstrumentPrice(
                    instrument, normalizedPrice, normalizedCurrency, normalizedProvider,
                    origin, priceType, providerReference.trim(), methodology, null,
                    effectiveAt, observedAt));
            markSnapshotPriceInvalidation(replacement, null, "Provider historical price revised");
            previous.linkReplacement(replacement.getId());
            priceRepository.saveAndFlush(previous);
            jdbcTemplate.update("""
                    INSERT INTO public.instrument_price_audit_logs (
                        id, instrument_price_id, action, actor, reason, occurred_at,
                        previous_price, new_price, previous_effective_at, new_effective_at,
                        related_price_id, metadata
                    ) VALUES (
                        gen_random_uuid(), ?, 'CORRECTED', 'SYSTEM_MARKET_DATA',
                        'Provider observation revised by an upstream market-data import',
                        CURRENT_TIMESTAMP, ?, ?, ?, ?, ?,
                        jsonb_build_object('provider', ?, 'projection', true)
                    )
                    """,
                    previous.getId(), previous.getPrice(), replacement.getPrice(),
                    java.sql.Timestamp.from(previous.getEffectiveAt()),
                    java.sql.Timestamp.from(replacement.getEffectiveAt()), replacement.getId(),
                    normalizedProvider);
            return replacement;
        }

        InstrumentPrice saved = priceRepository.saveAndFlush(new InstrumentPrice(
                instrument, normalizedPrice, normalizedCurrency, normalizedProvider,
                origin, priceType, providerReference.trim(), methodology, null,
                effectiveAt, observedAt));
        markSnapshotPriceInvalidation(saved, null, "Provider historical price added");
        return saved;
    }

    private InstrumentPrice persistPrice(
            UUID instrumentId,
            BigDecimal price,
            String currency,
            String source,
            PriceOrigin origin,
            PriceType priceType,
            String providerReference,
            String methodology,
            String manualReason,
            Instant effectiveAt,
            Instant observedAt) {
        if (instrumentId == null) {
            throw new IllegalArgumentException("Instrument ID is required");
        }
        if (price == null || price.signum() <= 0) {
            throw new IllegalArgumentException("Market price must be greater than zero");
        }
        BigDecimal normalizedPrice;
        try {
            normalizedPrice = price.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Market price cannot have more than 8 decimal places");
        }
        if (effectiveAt == null || observedAt == null) {
            throw new IllegalArgumentException("Price effective and observation timestamps are required");
        }
        if (source == null || source.isBlank() || source.trim().length() > 40) {
            throw new IllegalArgumentException("Price source is required and cannot exceed 40 characters");
        }

        InvestmentInstrument instrument = instrumentRepository.findByIdForUpdate(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        String normalizedCurrency = currency == null || currency.isBlank()
                ? instrument.getCurrency() : currency.trim().toUpperCase(Locale.ROOT);
        if (!instrument.getCurrency().equals(normalizedCurrency)) {
            throw new IllegalArgumentException("Price currency must match the instrument currency");
        }

        String normalizedSource = source.trim().toUpperCase(Locale.ROOT);
        if (priceRepository.existsActivePriceForInstrumentOnMarketDate(instrumentId, effectiveAt)) {
            throw new InstrumentPriceAlreadyExistsException();
        }

        try {
            InstrumentPrice saved = priceRepository.saveAndFlush(new InstrumentPrice(
                    instrument, normalizedPrice, normalizedCurrency, normalizedSource,
                    origin, priceType, providerReference, methodology, manualReason,
                    effectiveAt, observedAt));
            // Price history and the market-price event share one PostgreSQL transaction.
            outboxEventService.recordMarketPriceUpdated(saved);
            markSnapshotPriceInvalidation(saved, null, "Official or licensed historical price added");
            return saved;
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause.getMessage() != null
                        && (cause.getMessage().contains("uk_instrument_prices_source_effective")
                        || cause.getMessage().contains("uk_instrument_prices_one_active_per_day"))) {
                    throw new InstrumentPriceAlreadyExistsException();
                }
            }
            throw exception;
        }
    }

    @Transactional
    public InstrumentPrice correctPrice(
            UUID instrumentId,
            UUID priceId,
            BigDecimal correctedPrice,
            String reason,
            String actor) {
        if (instrumentId == null || priceId == null) {
            throw new IllegalArgumentException("Instrument and price IDs are required");
        }
        if (correctedPrice == null || correctedPrice.signum() <= 0) {
            throw new IllegalArgumentException("Corrected market price must be greater than zero");
        }
        BigDecimal normalizedPrice;
        try {
            normalizedPrice = correctedPrice.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Market price cannot have more than 8 decimal places");
        }
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new IllegalArgumentException("A correction reason is required and cannot exceed 500 characters");
        }
        if (actor == null || actor.isBlank() || actor.length() > 150) {
            throw new IllegalArgumentException("A valid correction actor is required");
        }

        InvestmentInstrument instrument = instrumentRepository.findByIdForUpdate(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        InstrumentPrice previous = priceRepository.findByIdAndInstrumentIdForUpdate(priceId, instrumentId)
                .orElseThrow(() -> new InstrumentPriceNotFoundException(instrumentId));
        if (previous.getStatus() != InstrumentPriceStatus.ACTIVE) {
            throw new InstrumentPriceNotEditableException(priceId);
        }
        if (previous.getPrice().compareTo(normalizedPrice) == 0) {
            throw new IllegalArgumentException("Corrected price must differ from the current active price");
        }

        Instant observedAt = Instant.now();
        InstrumentPrice replacement = new InstrumentPrice(
                instrument,
                normalizedPrice,
                previous.getCurrency(),
                previous.getSource(),
                previous.getOrigin(),
                previous.getPriceType(),
                previous.getProviderReference(),
                previous.getMethodology(),
                previous.getOrigin() == PriceOrigin.MANUAL ? reason.trim() : previous.getManualReason(),
                previous.getEffectiveAt(),
                observedAt);

        previous.markSuperseded();
        priceRepository.saveAndFlush(previous);
        InstrumentPrice saved = priceRepository.saveAndFlush(replacement);
        previous.linkReplacement(saved.getId());
        priceRepository.saveAndFlush(previous);

        jdbcTemplate.update("""
                INSERT INTO public.instrument_price_audit_logs (
                    id, instrument_price_id, action, actor, reason, occurred_at,
                    previous_price, new_price, previous_effective_at, new_effective_at,
                    related_price_id, metadata
                ) VALUES (
                    gen_random_uuid(), ?, 'CORRECTED', ?, ?, CURRENT_TIMESTAMP,
                    ?, ?, ?, ?, ?, jsonb_build_object('correction_type', 'price_replacement')
                )
                """,
                previous.getId(), actor, reason.trim(),
                previous.getPrice(), saved.getPrice(),
                previous.getEffectiveAt(), saved.getEffectiveAt(), saved.getId());

        outboxEventService.recordMarketPriceUpdated(saved);
        markSnapshotPriceInvalidation(saved, null, "Official or licensed historical price corrected");
        return saved;
    }

    private void markSnapshotPriceInvalidation(InstrumentPrice price, UUID ownerScope, String reason) {
        if (snapshotInvalidations == null || price == null
                || (price.getOrigin() != PriceOrigin.OFFICIAL_PROVIDER
                    && price.getOrigin() != PriceOrigin.LICENSED_PROVIDER)) {
            return;
        }
        LocalDate referenceDate = price.getEffectiveAt()
                .atZone(ZoneId.of("America/Sao_Paulo")).toLocalDate();
        snapshotInvalidations.markPriceChanged(price.getInstrument().getId(), referenceDate,
                price.getId(), price.getSource(), reason, ownerScope);
    }

    @Transactional(readOnly = true)
    public java.util.List<InstrumentPriceAuditEntryResponse> getAuditHistory(UUID instrumentId, UUID priceId) {
        if (!priceRepository.existsByIdAndInstrumentId(priceId, instrumentId)) {
            throw new InstrumentPriceNotFoundException(instrumentId);
        }
        return jdbcTemplate.query("""
                SELECT id, instrument_price_id, action, actor, reason, occurred_at,
                       previous_price, new_price, previous_effective_at, new_effective_at,
                       related_price_id
                FROM public.instrument_price_audit_logs
                WHERE instrument_price_id = ?
                ORDER BY occurred_at DESC, id DESC
                """,
                (resultSet, rowNumber) -> new InstrumentPriceAuditEntryResponse(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getObject("instrument_price_id", UUID.class),
                        resultSet.getString("action"),
                        resultSet.getString("actor"),
                        resultSet.getString("reason"),
                        resultSet.getTimestamp("occurred_at").toInstant(),
                        resultSet.getBigDecimal("previous_price"),
                        resultSet.getBigDecimal("new_price"),
                        resultSet.getTimestamp("previous_effective_at") == null
                                ? null : resultSet.getTimestamp("previous_effective_at").toInstant(),
                        resultSet.getTimestamp("new_effective_at") == null
                                ? null : resultSet.getTimestamp("new_effective_at").toInstant(),
                        resultSet.getObject("related_price_id", UUID.class)),
                priceId);
    }

    @Transactional(readOnly = true)
    public InstrumentPrice getLatest(UUID instrumentId) {
        if (!instrumentRepository.existsById(instrumentId)) {
            throw new InstrumentNotFoundException(instrumentId);
        }
        return priceRepository.findTopByInstrumentIdAndStatusOrderByEffectiveAtDescRecordedAtDesc(
                        instrumentId, InstrumentPriceStatus.ACTIVE)
                .orElseThrow(() -> new InstrumentPriceNotFoundException(instrumentId));
    }

    @Transactional(readOnly = true)
    public Page<InstrumentPrice> getHistory(UUID instrumentId, Pageable pageable) {
        if (!instrumentRepository.existsById(instrumentId)) {
            throw new InstrumentNotFoundException(instrumentId);
        }
        return priceRepository.findAllByInstrumentIdOrderByEffectiveAtDescRecordedAtDesc(instrumentId, pageable);
    }
}
