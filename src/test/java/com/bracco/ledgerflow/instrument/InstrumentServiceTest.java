package com.bracco.ledgerflow.instrument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InstrumentServiceTest {

    @Mock
    private InvestmentInstrumentRepository repository;

    @Mock
    private InstrumentPriceRepository priceRepository;

    @Mock
    private com.bracco.ledgerflow.investment.InvestmentTransactionRepository transactionRepository;

    @InjectMocks
    private InstrumentService instrumentService;

    @Test
    void shouldCreateInstrumentWithBRLAndNormalizedCode() {
        when(repository.findByNormalizedCode("tesouro.selic.2029")).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(InvestmentInstrument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InvestmentInstrument instrument = instrumentService.create(
                " tesouro.selic.2029 ",
                "Tesouro Selic 2029",
                AssetClass.FIXED_INCOME,
                null,
                null,
                "Tesouro Nacional",
                null,
                null
        );

        assertEquals("TESOURO.SELIC.2029", instrument.getCode());
        assertEquals("tesouro.selic.2029", instrument.getNormalizedCode());
        assertEquals("BRL", instrument.getCurrency());
        assertEquals(AssetClass.FIXED_INCOME, instrument.getAssetClass());
        assertEquals(InstrumentStatus.ACTIVE, instrument.getStatus());
    }

    @Test
    void shouldRejectDuplicateInstrumentCodeIgnoringCase() {
        InvestmentInstrument existing = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        when(repository.findByNormalizedCode("petr4")).thenReturn(Optional.of(existing));

        assertThrows(InstrumentAlreadyExistsException.class, () ->
                instrumentService.create(
                        "petr4", "Petrobras PN", AssetClass.EQUITY,
                        "BRL", null, "Petrobras", "B3", null));
    }


    @Test
    void shouldPreventCurrencyChangesAfterPriceHistoryExists() {
        InvestmentInstrument existing = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        when(repository.findByIdForUpdate(existing.getId())).thenReturn(Optional.of(existing));
        when(priceRepository.existsByInstrumentId(existing.getId())).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () ->
                instrumentService.update(
                        existing.getId(), "PETR4", "Petrobras PN", AssetClass.EQUITY,
                        "USD", null, "Petrobras", "B3", null));
    }

    @Test
    void shouldRejectUnsupportedCurrency() {
        assertThrows(IllegalArgumentException.class, () ->
                instrumentService.create(
                        "PETR4", "Petrobras PN", AssetClass.EQUITY,
                        "ZZZ", null, "Petrobras", "B3", null));
    }
}
