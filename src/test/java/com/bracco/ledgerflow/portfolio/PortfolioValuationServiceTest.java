package com.bracco.ledgerflow.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.bracco.ledgerflow.instrument.*;
import com.bracco.ledgerflow.user.User;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PortfolioValuationServiceTest {
    @Test
    void valuesPositionFromTheSelectedObservation() {
        var official = mock(InstrumentPriceRepository.class);
        var personal = mock(UserInstrumentPriceRepository.class);
        var position = mock(PortfolioPosition.class);
        var instrument = mock(InvestmentInstrument.class);
        var portfolio = mock(Portfolio.class);
        var owner = mock(User.class);
        UUID instrumentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 12, 23);
        when(position.getInstrument()).thenReturn(instrument);
        when(position.getPortfolio()).thenReturn(portfolio);
        when(portfolio.getOwner()).thenReturn(owner);
        when(instrument.getId()).thenReturn(instrumentId);
        when(owner.getId()).thenReturn(ownerId);
        when(position.getCurrency()).thenReturn("BRL");
        when(position.getQuantity()).thenReturn(new BigDecimal("5"));
        when(position.getCostBasis()).thenReturn(new BigDecimal("100"));
        var observation = new UserInstrumentPrice(ownerId, instrumentId, new BigDecimal("25"), "BRL",
                PriceType.MANUAL, date, Instant.now(), "MANUAL", "Statement");
        when(personal.findFirstByUserIdAndInstrumentIdAndCurrencyAndPriceTypeAndReferenceDateLessThanEqualAndSupersededAtIsNullOrderByReferenceDateDescRecordedAtDesc(
                ownerId, instrumentId, "BRL", PriceType.MANUAL, date)).thenReturn(Optional.of(observation));
        var result = new PortfolioValuationService(official, personal)
                .calculate(position, date, ValuationPriceSelection.Policy.PERSONAL_ONLY).orElseThrow();
        assertThat(result.valuation().marketValue()).isEqualByComparingTo("125");
        assertThat(result.valuation().unrealizedPnl()).isEqualByComparingTo("25");
        assertThat(result.price().source()).isEqualTo(ValuationPriceSelection.Source.PERSONAL);
        verifyNoInteractions(official);
    }
}
