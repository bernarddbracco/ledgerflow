package com.bracco.ledgerflow.marketdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import com.bracco.ledgerflow.marketdata.outbox.MarketDataOutboxService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MarketPriceImportServiceTest {

    @Mock private MarketDataProviderRepository providers;
    @Mock private MarketDataInstrumentRepository instruments;
    @Mock private MarketPriceRepository prices;
    @Mock private MarketDataInstrumentIdentifierRepository identifiers;
    @Mock private MarketDataOutboxService outbox;

    @InjectMocks private MarketPriceImportService service;

    @Test
    void republishesUnchangedTreasuryQuoteSoCoreCanRecoverFromEarlierDeadLetter() {
        MarketDataInstrument instrument = new MarketDataInstrument(
                "BR:TESOURO_DIRETO:IPCA-JS:20350515",
                "FIXED_INCOME",
                "Tesouro IPCA+ com Juros Semestrais 2035",
                "BRL",
                null);
        MarketDataProvider provider = mock(MarketDataProvider.class);
        when(provider.isEnabled()).thenReturn(true);
        when(providers.findById("TESOURO_DIRETO")).thenReturn(Optional.of(provider));
        when(instruments.findById(instrument.getId())).thenReturn(Optional.of(instrument));

        Instant effectiveAt = Instant.parse("2026-12-29T00:00:00Z");
        Instant firstObservedAt = Instant.parse("2026-12-29T12:00:00Z");
        String sourceRecordKey = "IPCA-JS:20350515|2026-12-29|PU_BASE_MANHA";
        String providerReference = "Tesouro IPCA+ com Juros Semestrais 2035|2026-12-29";
        MarketPrice stored = new MarketPrice(
                instrument,
                "TESOURO_DIRETO",
                sourceRecordKey,
                providerReference,
                new BigDecimal("4125.7500000000"),
                "BRL",
                "MARK_TO_MARKET",
                "Tesouro Transparente PU Base Manha (D0)",
                effectiveAt,
                firstObservedAt);
        when(prices.findByProviderCodeAndSourceRecordKey("TESOURO_DIRETO", sourceRecordKey))
                .thenReturn(Optional.of(stored));
        when(identifiers.findFirstByInstrument_IdAndProviderCode(instrument.getId(), "TESOURO_DIRETO"))
                .thenReturn(Optional.empty());

        var outcome = service.importPrice(
                instrument.getId(),
                "TESOURO_DIRETO",
                sourceRecordKey,
                providerReference,
                new BigDecimal("4125.7500000000"),
                "BRL",
                "MARK_TO_MARKET",
                "Tesouro Transparente PU Base Manha (D0)",
                effectiveAt,
                firstObservedAt.plusSeconds(60));

        assertThat(outcome).isEqualTo(MarketPriceImportService.ImportOutcome.UNCHANGED);
        verify(outbox).record(
                eq("market.price.updated"),
                eq("MarketDataInstrument"),
                eq(instrument.getId().toString()),
                anyMap());
    }
}
