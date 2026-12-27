package com.bracco.ledgerflow.instrument;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserInstrumentPriceTest {
    @Test
    void recordsIndependentObservationsForTheSameInstrument() {
        UUID instrument = UUID.randomUUID();
        var first = price(UUID.randomUUID(), instrument, "34.80", "Manual valuation");
        var second = price(UUID.randomUUID(), instrument, "35.20", "Broker statement");
        assertThat(first.getUserId()).isNotEqualTo(second.getUserId());
        assertThat(first.getInstrumentId()).isEqualTo(second.getInstrumentId());
        assertThat(first.getPrice()).isNotEqualByComparingTo(second.getPrice());
        assertThat(first.getCurrency()).isEqualTo("BRL");
    }

    @Test
    void requiresPositivePriceAndReason() {
        assertThatThrownBy(() -> price(UUID.randomUUID(), UUID.randomUUID(), "0", "Reason"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> price(UUID.randomUUID(), UUID.randomUUID(), "10", " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private UserInstrumentPrice price(UUID user, UUID instrument, String value, String reason) {
        return new UserInstrumentPrice(user, instrument, new BigDecimal(value), "brl", PriceType.MANUAL,
                LocalDate.of(2026, 12, 23), Instant.now(), "MANUAL", reason);
    }
}
