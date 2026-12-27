package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.outbox.OutboxEventService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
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

    public InstrumentPriceService(
            InvestmentInstrumentRepository instrumentRepository,
            InstrumentPriceRepository priceRepository,
            OutboxEventService outboxEventService) {
        this.instrumentRepository = instrumentRepository;
        this.priceRepository = priceRepository;
        this.outboxEventService = outboxEventService;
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

    @Transactional(readOnly = true)
    public InstrumentPrice getLatest(UUID instrumentId) {
        if (!instrumentRepository.existsById(instrumentId)) {
            throw new InstrumentNotFoundException(instrumentId);
        }
        return priceRepository.findTopByInstrumentIdOrderByEffectiveAtDescRecordedAtDesc(instrumentId)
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
