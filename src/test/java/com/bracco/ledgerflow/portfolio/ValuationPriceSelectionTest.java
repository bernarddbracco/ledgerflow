package com.bracco.ledgerflow.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bracco.ledgerflow.portfolio.ValuationPriceSelection.Observation;
import com.bracco.ledgerflow.portfolio.ValuationPriceSelection.Policy;
import com.bracco.ledgerflow.portfolio.ValuationPriceSelection.Source;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ValuationPriceSelectionTest {
    private final LocalDate date = LocalDate.of(2026, 12, 23);

    @Test
    void personalAndOfficialPricesRemainIndependent() {
        var official = observation("35.00", date, Source.OFFICIAL);
        var personal = observation("34.80", date, Source.PERSONAL);
        assertThat(ValuationPriceSelection.select(Policy.OFFICIAL_ONLY, date, "BRL",
                Optional.of(official), Optional.of(personal))).contains(official);
        assertThat(ValuationPriceSelection.select(Policy.PREFER_PERSONAL, date, "BRL",
                Optional.of(official), Optional.of(personal))).contains(personal);
    }

    @Test
    void excludesFuturePricesAndFallsBackOnlyWhenRequested() {
        var official = observation("35.00", date, Source.OFFICIAL);
        var future = observation("34.80", date.plusDays(1), Source.PERSONAL);
        assertThat(ValuationPriceSelection.select(Policy.PREFER_PERSONAL, date, "BRL",
                Optional.of(official), Optional.of(future))).contains(official);
        assertThat(ValuationPriceSelection.select(Policy.PERSONAL_ONLY, date, "BRL",
                Optional.of(official), Optional.of(future))).isEmpty();
    }

    @Test
    void rejectsCurrencyMismatch() {
        var official = observation("35.00", date, Source.OFFICIAL);
        assertThatThrownBy(() -> ValuationPriceSelection.select(Policy.OFFICIAL_ONLY, date, "USD",
                Optional.of(official), Optional.empty())).isInstanceOf(IllegalArgumentException.class);
    }

    private Observation observation(String value, LocalDate referenceDate, Source source) {
        return new Observation(new BigDecimal(value), "BRL", referenceDate, Instant.now(), source);
    }
}
