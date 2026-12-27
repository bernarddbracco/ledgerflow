package com.bracco.ledgerflow.instrument;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PortfolioInstrumentAliasTest {
    @Test
    void keepsAliasesIndependentForDifferentPortfolios() {
        UUID instrument = UUID.randomUUID();
        var first = new PortfolioInstrumentAlias(UUID.randomUUID(), instrument, " Petrobras ", Instant.now());
        var second = new PortfolioInstrumentAlias(UUID.randomUUID(), instrument, "Energia", Instant.now());
        first.rename("Petro", Instant.now());
        assertThat(first.getAlias()).isEqualTo("Petro");
        assertThat(second.getAlias()).isEqualTo("Energia");
    }

    @Test
    void rejectsBlankAlias() {
        assertThatThrownBy(() -> new PortfolioInstrumentAlias(
                UUID.randomUUID(), UUID.randomUUID(), " ", Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
