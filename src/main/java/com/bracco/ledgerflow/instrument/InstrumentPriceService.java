package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.outbox.OutboxEventService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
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

    @Transactional
    public InstrumentPrice create(
            UUID instrumentId,
            BigDecimal price,
            String currency,
            String source,
            Instant effectiveAt) {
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
        if (effectiveAt == null) {
            throw new IllegalArgumentException("Price effective timestamp is required");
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
        if (priceRepository.existsByInstrumentIdAndSourceAndEffectiveAt(
                instrumentId, normalizedSource, effectiveAt)) {
            throw new InstrumentPriceAlreadyExistsException();
        }

        try {
            InstrumentPrice saved = priceRepository.saveAndFlush(new InstrumentPrice(
                    instrument, normalizedPrice, normalizedCurrency, normalizedSource, effectiveAt));
            // Price history and the market-price event share one PostgreSQL transaction.
            outboxEventService.recordMarketPriceUpdated(saved);
            return saved;
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause.getMessage() != null
                        && cause.getMessage().contains("uk_instrument_prices_source_effective")) {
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
