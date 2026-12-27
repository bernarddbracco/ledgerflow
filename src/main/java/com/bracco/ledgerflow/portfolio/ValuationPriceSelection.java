package com.bracco.ledgerflow.portfolio;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Currency;
import java.util.Objects;
import java.util.Optional;

/** Selects between already supplied price observations for the same instrument. */
public final class ValuationPriceSelection {

    private ValuationPriceSelection() {}

    public enum Policy { OFFICIAL_ONLY, PREFER_PERSONAL, PERSONAL_ONLY }
    public enum Source { OFFICIAL, PERSONAL }

    public record Observation(BigDecimal price, String currency, LocalDate referenceDate,
                              Instant recordedAt, Source source, Instant effectiveAt) {
        public Observation(BigDecimal price, String currency, LocalDate referenceDate,
                Instant recordedAt, Source source) {
            this(price, currency, referenceDate, recordedAt, source,
                    referenceDate.atStartOfDay(ZoneId.of("America/Sao_Paulo")).toInstant());
        }

        public Observation {
            if (price == null || price.signum() <= 0) throw new IllegalArgumentException("Price must be positive");
            Currency.getInstance(Objects.requireNonNull(currency));
            Objects.requireNonNull(referenceDate);
            Objects.requireNonNull(recordedAt);
            Objects.requireNonNull(source);
            Objects.requireNonNull(effectiveAt);
        }
    }

    public static Optional<Observation> select(Policy policy, LocalDate asOf, String currency,
            Optional<Observation> official, Optional<Observation> personal) {
        Objects.requireNonNull(policy);
        Objects.requireNonNull(asOf);
        Currency.getInstance(Objects.requireNonNull(currency));
        return switch (policy) {
            case OFFICIAL_ONLY -> eligible(official, Source.OFFICIAL, asOf, currency);
            case PERSONAL_ONLY -> eligible(personal, Source.PERSONAL, asOf, currency);
            case PREFER_PERSONAL -> eligible(personal, Source.PERSONAL, asOf, currency)
                    .or(() -> eligible(official, Source.OFFICIAL, asOf, currency));
        };
    }

    private static Optional<Observation> eligible(Optional<Observation> observation, Source source,
            LocalDate asOf, String currency) {
        return observation.filter(item -> {
            if (item.source() != source) throw new IllegalArgumentException("Unexpected price source");
            if (!item.currency().equals(currency)) throw new IllegalArgumentException("Price currency mismatch");
            return !item.referenceDate().isAfter(asOf);
        });
    }
}
