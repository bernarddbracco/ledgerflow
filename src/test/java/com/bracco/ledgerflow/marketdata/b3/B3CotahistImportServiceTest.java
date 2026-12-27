package com.bracco.ledgerflow.marketdata.b3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.bracco.ledgerflow.instrument.InstrumentPriceService;
import com.bracco.ledgerflow.instrument.InstrumentStatus;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.PriceOrigin;
import com.bracco.ledgerflow.instrument.PriceType;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class B3CotahistImportServiceTest {

    @Test
    void importsMatchingInstrumentAndSkipsConflictingIsin() throws Exception {
        var parser = mock(B3CotahistParser.class);
        var instruments = mock(InvestmentInstrumentRepository.class);
        var prices = mock(InstrumentPriceService.class);
        var instrument = mock(InvestmentInstrument.class);
        var reader = new StringReader("");
        var date = LocalDate.of(2026, 12, 23);
        var price = new BigDecimal("35.42");
        var id = UUID.randomUUID();
        when(parser.parse(reader)).thenReturn(List.of(
                new B3CotahistParser.Quote("PETR4", "BRPETRACNPR6", date, price),
                new B3CotahistParser.Quote("PETR4", "OTHER", date, price)));
        when(instruments.findByNormalizedCode("petr4")).thenReturn(Optional.of(instrument));
        when(instrument.getId()).thenReturn(id);
        when(instrument.getIsin()).thenReturn("BRPETRACNPR6");
        when(instrument.getStatus()).thenReturn(InstrumentStatus.ACTIVE);
        when(instrument.getCurrency()).thenReturn("BRL");

        var result = new B3CotahistImportService(parser, instruments, prices).importFile(reader);

        assertThat(result.imported()).isEqualTo(1);
        assertThat(result.skipped()).isEqualTo(1);
        Instant effective = date.atStartOfDay(ZoneId.of("America/Sao_Paulo")).toInstant();
        verify(prices).importProviderPrice(eq(id), eq(price), eq("BRL"), eq("B3_COTAHIST"),
                eq("PETR4:2026-12-23"), eq(PriceOrigin.LICENSED_PROVIDER),
                eq(PriceType.MARK_TO_MARKET), anyString(), eq(effective), any(Instant.class));
        verifyNoMoreInteractions(prices);
    }
}
