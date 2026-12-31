package com.bracco.ledgerflow.portfolio.history;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Objects;
import java.util.Locale;
import java.util.UUID;

/**
 * A captured market-price observation. Coupon or income PUs must never be
 * adapted to this type unless they are independently valid market quotations.
 */
public record HistoricalPriceObservation(
        UUID id,
        UUID instrumentId,
        LocalDate referenceDate,
        BigDecimal price,
        String currency,
        String source,
        SourceType sourceType,
        Instant effectiveAt,
        Instant recordedAt) {

    public HistoricalPriceObservation(
            UUID id, UUID instrumentId, LocalDate referenceDate, BigDecimal price,
            String currency, String source, Instant recordedAt) {
        this(id, instrumentId, referenceDate, price, currency, source, SourceType.OTHER,
                referenceDate.atStartOfDay(java.time.ZoneId.of("America/Sao_Paulo")).toInstant(), recordedAt);
    }

    public HistoricalPriceObservation {
        Objects.requireNonNull(id, "Price observation id is required");
        Objects.requireNonNull(instrumentId, "Instrument id is required");
        Objects.requireNonNull(referenceDate, "Price reference date is required");
        Objects.requireNonNull(price, "Price is required");
        if (price.signum() <= 0 || price.scale() > 8 || price.precision() - price.scale() > 16) {
            throw new IllegalArgumentException("Price must be positive and fit numeric(24,8)");
        }
        currency = Objects.requireNonNull(currency, "Currency is required").trim().toUpperCase(Locale.ROOT);
        Currency.getInstance(currency);
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("Price source is required");
        }
        source = source.trim();
        Objects.requireNonNull(sourceType, "Price source type is required");
        Objects.requireNonNull(effectiveAt, "Price effective-at timestamp is required");
        Objects.requireNonNull(recordedAt, "Price recorded-at timestamp is required");
    }
    public enum SourceType { OFFICIAL, PERSONAL, OTHER }
}
