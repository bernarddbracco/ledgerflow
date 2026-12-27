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
    void shouldRecordManualPriceWithExplicitProvenanceAndPublishEvent() {
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        Instant effectiveAt = Instant.parse("2026-12-26T14:00:00Z");

        when(instrumentRepository.findByIdForUpdate(instrument.getId())).thenReturn(Optional.of(instrument));
        when(priceRepository.existsByInstrumentIdAndSourceAndEffectiveAt(
                instrument.getId(), "MANUAL", effectiveAt)).thenReturn(false);
        when(priceRepository.saveAndFlush(any(InstrumentPrice.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InstrumentPrice price = priceService.createManual(
                instrument.getId(), new BigDecimal("25.125"), "brl", "manual",
                PriceType.CLOSE, "Imported from broker statement", effectiveAt);

        assertEquals(new BigDecimal("25.12500000"), price.getPrice());
        assertEquals("BRL", price.getCurrency());
        assertEquals("MANUAL", price.getSource());
        assertEquals(PriceOrigin.MANUAL, price.getOrigin());
        assertEquals(PriceType.CLOSE, price.getPriceType());
        assertEquals("Imported from broker statement", price.getManualReason());
        verify(outboxEventService).recordMarketPriceUpdated(price);
    }

    @Test
    void shouldRejectManualPriceWithoutAuditReason() {
        assertThrows(IllegalArgumentException.class, () ->
                priceService.createManual(
                        java.util.UUID.randomUUID(), new BigDecimal("25"), "BRL", "MANUAL",
                        PriceType.CLOSE, " ", Instant.now()));
    }

    @Test
    void shouldImportProviderPriceWithObservationAndReferenceMetadata() {
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        Instant effectiveAt = Instant.parse("2026-12-26T20:00:00Z");
        Instant observedAt = Instant.parse("2026-12-26T20:01:12Z");

        when(instrumentRepository.findByIdForUpdate(instrument.getId())).thenReturn(Optional.of(instrument));
        when(priceRepository.existsByInstrumentIdAndSourceAndEffectiveAt(
                instrument.getId(), "B3", effectiveAt)).thenReturn(false);
        when(priceRepository.saveAndFlush(any(InstrumentPrice.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InstrumentPrice price = priceService.importProviderPrice(
                instrument.getId(), new BigDecimal("25.125"), "BRL", "B3",
                "PETR4:2026-12-26:CLOSE", PriceOrigin.LICENSED_PROVIDER,
                PriceType.CLOSE, "Official closing auction", effectiveAt, observedAt);

        assertEquals(PriceOrigin.LICENSED_PROVIDER, price.getOrigin());
        assertEquals(PriceType.CLOSE, price.getPriceType());
        assertEquals("PETR4:2026-12-26:CLOSE", price.getProviderReference());
        assertEquals("Official closing auction", price.getMethodology());
        assertEquals(observedAt, price.getObservedAt());
        verify(outboxEventService).recordMarketPriceUpdated(price);
    }

    @Test
    void shouldRejectProviderPriceWithoutExternalReference() {
        assertThrows(IllegalArgumentException.class, () ->
                priceService.importProviderPrice(
                        java.util.UUID.randomUUID(), new BigDecimal("25"), "BRL", "B3",
                        " ", PriceOrigin.LICENSED_PROVIDER, PriceType.CLOSE,
                        null, Instant.now(), Instant.now()));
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
