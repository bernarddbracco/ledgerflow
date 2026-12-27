package com.bracco.ledgerflow.instrument;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InstrumentObservationServiceTest {
    private final PortfolioInstrumentAliasRepository aliases = mock(PortfolioInstrumentAliasRepository.class);
    private final UserInstrumentPriceRepository prices = mock(UserInstrumentPriceRepository.class);
    private final InstrumentObservationService service = new InstrumentObservationService(aliases, prices);

    @Test
    void renamesAnExistingPortfolioAlias() {
        UUID portfolio = UUID.randomUUID();
        UUID instrument = UUID.randomUUID();
        var alias = new PortfolioInstrumentAlias(portfolio, instrument, "Old", Instant.now());
        when(aliases.findByPortfolioIdAndInstrumentId(portfolio, instrument)).thenReturn(Optional.of(alias));
        when(aliases.saveAndFlush(alias)).thenReturn(alias);
        assertThat(service.nameForPortfolio(portfolio, instrument, " New ").getAlias()).isEqualTo("New");
    }

    @Test
    void retainsPreviousPriceWhenRecordingARevision() {
        UUID user = UUID.randomUUID();
        UUID instrument = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 12, 23);
        var previous = new UserInstrumentPrice(user, instrument, new BigDecimal("10"), "BRL",
                PriceType.MANUAL, date, Instant.now().minusSeconds(60), "MANUAL", "Initial");
        when(prices.findByUserIdAndInstrumentIdAndCurrencyAndPriceTypeAndReferenceDateAndSupersededAtIsNull(
                user, instrument, "BRL", PriceType.MANUAL, date)).thenReturn(Optional.of(previous));
        when(prices.saveAndFlush(any(UserInstrumentPrice.class))).thenAnswer(call -> call.getArgument(0));
        var revised = service.recordManualPrice(user, instrument, new BigDecimal("11"), "brl", date, "Correction");
        assertThat(previous.getSupersededAt()).isNotNull();
        assertThat(revised.getPrice()).isEqualByComparingTo("11");
        assertThat(revised.getUserId()).isEqualTo(user);
        verify(prices).saveAndFlush(previous);
    }
}
