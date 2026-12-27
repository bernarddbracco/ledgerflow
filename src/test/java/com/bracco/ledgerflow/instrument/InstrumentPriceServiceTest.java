package com.bracco.ledgerflow.instrument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.outbox.OutboxEventService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InstrumentPriceServiceTest {

    @Mock
    private InvestmentInstrumentRepository instrumentRepository;

    @Mock
    private InstrumentPriceRepository priceRepository;

    @Mock
    private OutboxEventService outboxEventService;

    @InjectMocks
    private InstrumentPriceService priceService;

    @Test
    void shouldRecordPriceAndPublishMarketPriceEvent() {
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        Instant effectiveAt = Instant.parse("2026-12-26T14:00:00Z");

        when(instrumentRepository.findByIdForUpdate(instrument.getId())).thenReturn(Optional.of(instrument));
        when(priceRepository.existsByInstrumentIdAndSourceAndEffectiveAt(
                instrument.getId(), "MANUAL", effectiveAt)).thenReturn(false);
        when(priceRepository.saveAndFlush(any(InstrumentPrice.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InstrumentPrice price = priceService.create(
                instrument.getId(), new BigDecimal("25.125"), "brl", " manual ", effectiveAt);

        assertEquals(new BigDecimal("25.12500000"), price.getPrice());
        assertEquals("BRL", price.getCurrency());
        assertEquals("MANUAL", price.getSource());
        verify(outboxEventService).recordMarketPriceUpdated(price);
    }

    @Test
    void shouldRejectDuplicatePriceSnapshot() {
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        Instant effectiveAt = Instant.parse("2026-12-26T14:00:00Z");

        when(instrumentRepository.findByIdForUpdate(instrument.getId())).thenReturn(Optional.of(instrument));
        when(priceRepository.existsByInstrumentIdAndSourceAndEffectiveAt(
                instrument.getId(), "MANUAL", effectiveAt)).thenReturn(true);

        assertThrows(InstrumentPriceAlreadyExistsException.class, () ->
                priceService.create(
                        instrument.getId(), new BigDecimal("25"), "BRL", "MANUAL", effectiveAt));
    }

    @Test
    void shouldRejectPriceInDifferentCurrencyFromInstrument() {
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        when(instrumentRepository.findByIdForUpdate(instrument.getId())).thenReturn(Optional.of(instrument));

        assertThrows(IllegalArgumentException.class, () ->
                priceService.create(
                        instrument.getId(), new BigDecimal("25"), "USD", "MANUAL", Instant.now()));
    }
}
