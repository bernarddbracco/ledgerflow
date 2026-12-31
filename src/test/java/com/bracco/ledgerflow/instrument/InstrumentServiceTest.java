package com.bracco.ledgerflow.instrument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;

@ExtendWith(MockitoExtension.class)
class InstrumentServiceTest {

    @Mock
    private InvestmentInstrumentRepository repository;

    @Mock
    private InstrumentPriceRepository priceRepository;

    @Mock
    private com.bracco.ledgerflow.investment.InvestmentTransactionRepository transactionRepository;

    @Mock
    private InstrumentIdentifierRepository identifiers;

    @Mock
    private PortfolioPositionRepository positions;

    @Mock
    private com.bracco.ledgerflow.investment.InvestmentLotRepository lots;

    @InjectMocks
    private InstrumentService instrumentService;

    @Test
    void shouldRejectCvmFundOnboardingWithoutAValidCnpj() {
        assertThrows(IllegalArgumentException.class,
                () -> instrumentService.registerCvmFund("123", "Example Fund"));
        verify(repository, never()).findAllByCvmCnpj(any());
    }

    @Test
    void shouldCreateCvmFundWithItsOfficialCnpj() {
        when(repository.findAllByCvmCnpj("12345678000195")).thenReturn(List.of());
        when(repository.saveAndFlush(any(InvestmentInstrument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InvestmentInstrument instrument = instrumentService.registerCvmFund(
                "12.345.678/0001-95", "Example CVM Fund");

        assertEquals("12345678000195", instrument.getCvmCnpj());
        assertEquals("CVM-12345678000195", instrument.getCode());
        assertEquals(AssetClass.INVESTMENT_FUND, instrument.getAssetClass());
        assertEquals(FundType.OTHER, instrument.getFundType());
    }

    @Test
    void shouldDefaultBrazilianFundToOnshoreAndAllowExplicitOffshoreClassification() {
        InvestmentInstrument fund = new InvestmentInstrument(
                "FUND1", "fund1", "Example Fund", AssetClass.INVESTMENT_FUND,
                "BRL", null, null, null, null, null, FundType.FIXED_INCOME);

        assertEquals(FundDomicile.ONSHORE, fund.getFundDomicile());
        fund.assignFundDomicile(FundDomicile.OFFSHORE);
        assertEquals(FundDomicile.OFFSHORE, fund.getFundDomicile());
    }

    @Test
    void shouldRejectFundDomicileForNonFundInstruments() {
        InvestmentInstrument equity = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);

        assertThrows(IllegalArgumentException.class,
                () -> equity.assignFundDomicile(FundDomicile.OFFSHORE));
    }

    @Test
    void shouldReuseAnAlreadyOnboardedCvmFundByCnpj() {
        InvestmentInstrument existing = new InvestmentInstrument(
                "CVM-12345678000195", "cvm-12345678000195", "Example CVM Fund",
                AssetClass.INVESTMENT_FUND, "BRL", null, "CVM", null, null);
        existing.assignCvmCnpj("12345678000195");
        when(repository.findAllByCvmCnpj("12345678000195")).thenReturn(List.of(existing));

        assertSame(existing, instrumentService.registerCvmFund(
                "12.345.678/0001-95", "Different submitted name"));
        verify(repository, never()).saveAndFlush(any(InvestmentInstrument.class));
    }


    @Test
    void shouldRejectLegacyCvmOnboardingWhenCnpjIsSharedByMultipleRegistrations() {
        InvestmentInstrument first = new InvestmentInstrument(
                "CVM-F-1", "cvm-f-1", "Fund registration 1",
                AssetClass.INVESTMENT_FUND, "BRL", null, "CVM", null, null, null, FundType.OTHER);
        InvestmentInstrument second = new InvestmentInstrument(
                "CVM-F-2", "cvm-f-2", "Fund registration 2",
                AssetClass.INVESTMENT_FUND, "BRL", null, "CVM", null, null, null, FundType.OTHER);
        when(repository.findAllByCvmCnpj("12345678000195")).thenReturn(List.of(first, second));

        assertThrows(IllegalStateException.class, () -> instrumentService.registerCvmFund(
                "12.345.678/0001-95", "Example CVM Fund"));
        verify(repository, never()).saveAndFlush(any(InvestmentInstrument.class));
    }

    @Test
    void shouldCreateInstrumentWithBRLAndNormalizedCode() {
        when(repository.findByNormalizedCodeAndMaturityDate(
                "tesouro.selic.2029", java.time.LocalDate.of(2029, 1, 1))).thenReturn(Optional.empty());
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
                java.time.LocalDate.of(2029, 1, 1)
        );

        assertEquals("TESOURO.SELIC.2029", instrument.getCode());
        assertEquals("tesouro.selic.2029", instrument.getNormalizedCode());
        assertEquals("BRL", instrument.getCurrency());
        assertEquals(AssetClass.FIXED_INCOME, instrument.getAssetClass());
        assertEquals(java.time.LocalDate.of(2029, 1, 1), instrument.getMaturityDate());
        assertEquals(InstrumentStatus.ACTIVE, instrument.getStatus());
    }


    @Test
    void shouldAllowTheSameBondCodeWithDifferentMaturityDates() {
        when(repository.findByNormalizedCodeAndMaturityDate(
                "ntnb", java.time.LocalDate.of(2030, 5, 15))).thenReturn(Optional.empty());
        when(repository.findByNormalizedCodeAndMaturityDate(
                "ntnb", java.time.LocalDate.of(2035, 5, 15))).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(InvestmentInstrument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InvestmentInstrument first = instrumentService.create(
                "NTNB", "Tesouro IPCA+ 2030", AssetClass.FIXED_INCOME,
                "BRL", null, "Tesouro Nacional", "B3", java.time.LocalDate.of(2030, 5, 15));
        InvestmentInstrument second = instrumentService.create(
                "NTNB", "Tesouro IPCA+ 2035", AssetClass.FIXED_INCOME,
                "BRL", null, "Tesouro Nacional", "B3", java.time.LocalDate.of(2035, 5, 15));

        assertEquals(first.getNormalizedCode(), second.getNormalizedCode());
        assertEquals(java.time.LocalDate.of(2030, 5, 15), first.getMaturityDate());
        assertEquals(java.time.LocalDate.of(2035, 5, 15), second.getMaturityDate());
        org.junit.jupiter.api.Assertions.assertNotEquals(first.getId(), second.getId());
    }

    @Test
    void shouldReuseBondOnlyWhenBothCodeAndMaturityMatch() {
        InvestmentInstrument existing = new InvestmentInstrument(
                "NTNB", "ntnb", "Tesouro IPCA+ 2030", AssetClass.FIXED_INCOME,
                "BRL", null, "Tesouro Nacional", "B3", java.time.LocalDate.of(2030, 5, 15));
        when(repository.findByNormalizedCodeAndMaturityDate(
                "ntnb", java.time.LocalDate.of(2030, 5, 15))).thenReturn(Optional.of(existing));

        assertSame(existing, instrumentService.create(
                "NTNB", "Tesouro IPCA+ 2030", AssetClass.FIXED_INCOME,
                "BRL", null, "Tesouro Nacional", "B3", java.time.LocalDate.of(2030, 5, 15)));
    }

    @Test
    void shouldRequireMaturityDateForFixedIncomeBondIdentity() {
        assertThrows(IllegalArgumentException.class, () -> instrumentService.create(
                "NTNB", "Tesouro IPCA+", AssetClass.FIXED_INCOME,
                "BRL", null, "Tesouro Nacional", "B3", null));
    }

    @Test
    void shouldReuseInstrumentForTheSameCodeIgnoringCase() {
        InvestmentInstrument existing = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        when(repository.findByNormalizedCodeAndAssetClassNot("petr4", AssetClass.FIXED_INCOME)).thenReturn(Optional.of(existing));

        assertSame(existing, instrumentService.create(
                "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null));
    }

    @Test
    void shouldRejectConflictingIsinForTheSameCode() {
        var existing = new InvestmentInstrument("PETR4", "petr4", "Petrobras PN",
                AssetClass.EQUITY, "BRL", "BRPETRACNPR6", null, "B3", null);
        when(repository.findByNormalizedCodeAndAssetClassNot("petr4", AssetClass.FIXED_INCOME)).thenReturn(Optional.of(existing));
        assertThrows(InstrumentAlreadyExistsException.class, () -> instrumentService.create(
                "PETR4", "Other", AssetClass.EQUITY, "BRL", "BROTHERACN12", null, "B3", null));
    }

    @Test
    void shouldCreateUsingIsinWhenCodeIsMissing() {
        when(repository.saveAndFlush(any(InvestmentInstrument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        var instrument = instrumentService.create(null, "Instrument", AssetClass.EQUITY,
                "BRL", "BRPETRACNPR6", null, null, null);
        assertEquals("ISIN-BRPETRACNPR6", instrument.getCode());
        assertEquals("BRPETRACNPR6", instrument.getIsin());
    }

    @Test
    void shouldRegisterAnotherCodeForTheSameIsin() {
        var existing = new InvestmentInstrument("PETR4", "petr4", "Petrobras PN",
                AssetClass.EQUITY, "BRL", "BRPETRACNPR6", null, "B3", null);
        when(repository.findByIsin("BRPETRACNPR6")).thenReturn(Optional.of(existing));
        assertSame(existing, instrumentService.create("PETR4.ALT", "Petrobras",
                AssetClass.EQUITY, "BRL", "BRPETRACNPR6", null, "B3", null));
        verify(identifiers).saveAndFlush(argThat(identifier ->
                identifier.getInstrumentId().equals(existing.getId())
                        && identifier.getKind() == InstrumentIdentifier.Kind.CODE
                        && identifier.getNormalizedValue().equals("petr4.alt")));
        verify(repository, never()).saveAndFlush(any(InvestmentInstrument.class));
    }

    @Test
    void shouldListActiveInstrumentsWithoutPassingNullSearchParameterToSql() {
        when(repository.findAllByStatusOrderByNameAsc(InstrumentStatus.ACTIVE))
                .thenReturn(List.of());

        assertEquals(List.of(), instrumentService.search(null, null, null));

        verify(repository).findAllByStatusOrderByNameAsc(InstrumentStatus.ACTIVE);
        verify(repository, never()).search(any(), any(), any());
    }

    @Test
    void shouldFilterByAssetClassWhenSearchTextIsBlank() {
        when(repository.findAllByStatusAndAssetClassOrderByNameAsc(
                InstrumentStatus.ACTIVE, AssetClass.FIXED_INCOME))
                .thenReturn(List.of());

        assertEquals(List.of(), instrumentService.search("  ", AssetClass.FIXED_INCOME, null));

        verify(repository).findAllByStatusAndAssetClassOrderByNameAsc(
                InstrumentStatus.ACTIVE, AssetClass.FIXED_INCOME);
        verify(repository, never()).search(any(), any(), any());
    }

    @Test
    void shouldUseNonNullTextParameterForInstrumentSearch() {
        when(repository.search(InstrumentStatus.ACTIVE, null, "tesouro"))
                .thenReturn(List.of());

        assertEquals(List.of(), instrumentService.search(" tesouro ", null, null));

        verify(repository).search(InstrumentStatus.ACTIVE, null, "tesouro");
    }

    @Test
    void shouldRejectEditingInstrumentUsedByAnotherUsersPortfolio() {
        InvestmentInstrument existing = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        var userId = java.util.UUID.randomUUID();
        when(repository.findByIdForUpdate(existing.getId())).thenReturn(Optional.of(existing));
        when(positions.countDistinctOwnersOtherThan(existing.getId(), userId)).thenReturn(1L);

        assertThrows(InstrumentSharedException.class, () -> instrumentService.updateForUser(
                existing.getId(), "PETR4", "Petrobras PN Updated", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null, null, null, userId));

        verify(repository, never()).saveAndFlush(any(InvestmentInstrument.class));
    }

    @Test
    void shouldMarkInstrumentEditableWhenNoOtherUserHasEverHeldIt() {
        var instrumentId = java.util.UUID.randomUUID();
        var userId = java.util.UUID.randomUUID();
        when(positions.countDistinctOwnersOtherThan(instrumentId, userId)).thenReturn(0L);

        org.junit.jupiter.api.Assertions.assertTrue(instrumentService.isEditableByUser(instrumentId, userId));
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
    void shouldAllowChangingTheOriginalCodeWhenTheInstrumentIsEditable() {
        var existing = new InvestmentInstrument("PETR4", "petr4", "Petrobras PN",
                AssetClass.EQUITY, "BRL", null, null, null, null);
        when(repository.findByIdForUpdate(existing.getId())).thenReturn(Optional.of(existing));
        when(repository.findByNormalizedCodeAndAssetClassNot("petr3", AssetClass.FIXED_INCOME))
                .thenReturn(Optional.empty());
        when(repository.saveAndFlush(existing)).thenReturn(existing);
        when(identifiers.findByKindAndNormalizedValue(InstrumentIdentifier.Kind.CODE, "petr3"))
                .thenReturn(Optional.empty());

        InvestmentInstrument updated = instrumentService.update(
                existing.getId(), "PETR3", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, null, null, null);

        assertEquals("PETR3", updated.getCode());
        assertEquals("petr3", updated.getNormalizedCode());
        verify(repository).saveAndFlush(existing);
    }

    @Test
    void shouldNotDeactivateAnInstrumentWithOpenPositions() {
        var existing = new InvestmentInstrument("PETR4", "petr4", "Petrobras PN",
                AssetClass.EQUITY, "BRL", null, null, null, null);
        when(repository.findByIdForUpdate(existing.getId())).thenReturn(Optional.of(existing));
        when(positions.countOpenPositions(existing.getId())).thenReturn(1L);
        assertThrows(InstrumentHasPositionsException.class, () -> instrumentService.deactivate(existing.getId()));
        assertEquals(InstrumentStatus.ACTIVE, existing.getStatus());
    }

    @Test
    void shouldAccountForLegacyOpeningWhenCheckingPendingPositions() {
        var existing = new InvestmentInstrument("PETR4", "petr4", "Petrobras PN",
                AssetClass.EQUITY, "BRL", null, null, null, null);
        var portfolioId = java.util.UUID.randomUUID();
        when(repository.findByIdForUpdate(existing.getId())).thenReturn(Optional.of(existing));
        when(transactionRepository.findPortfoliosForInstrument(existing.getId(),
                com.bracco.ledgerflow.investment.InvestmentTransactionStatus.CONFIRMED))
                .thenReturn(List.of(portfolioId));
        var baseline = java.time.Instant.now();
        when(lots.findLegacyOpeningBaselineAt(portfolioId, existing.getId())).thenReturn(baseline);
        when(lots.sumLegacyOpeningQuantity(portfolioId, existing.getId())).thenReturn(new BigDecimal("5"));
        when(transactionRepository.calculateNetQuantityAfter(portfolioId, existing.getId(),
                com.bracco.ledgerflow.investment.InvestmentTransactionStatus.CONFIRMED,
                com.bracco.ledgerflow.investment.InvestmentTransactionSide.BUY, baseline))
                .thenReturn(new BigDecimal("-5"));
        assertEquals(InstrumentStatus.INACTIVE, instrumentService.deactivate(existing.getId()).getStatus());
    }

    @Test
    void shouldAllowReclassifyingEquityAsOptions() {
        InvestmentInstrument existing = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        when(repository.findByIdForUpdate(existing.getId())).thenReturn(Optional.of(existing));
        when(repository.findByNormalizedCodeAndAssetClassNot("petr4", AssetClass.FIXED_INCOME))
                .thenReturn(Optional.of(existing));
        when(repository.saveAndFlush(existing)).thenReturn(existing);

        InvestmentInstrument updated = instrumentService.update(
                existing.getId(), "PETR4", "Petrobras PN", AssetClass.OPTIONS,
                "BRL", null, "Petrobras", "B3", null, null, null);

        assertEquals(AssetClass.OPTIONS, updated.getAssetClass());
        verify(repository).saveAndFlush(existing);
    }

    @Test
    void shouldRequirePositivePointValueForFuturesOnly() {
        assertThrows(IllegalArgumentException.class, () -> instrumentService.create(
                "WINFUT", "Mini Ibovespa", AssetClass.FUTURES,
                "BRL", null, null, "B3", null, null, null));

        assertThrows(IllegalArgumentException.class, () -> instrumentService.create(
                "PETR4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null, new BigDecimal("1"), null));
    }

    @Test
    void shouldRequireFundClassificationForFundAssets() {
        assertThrows(IllegalArgumentException.class, () -> instrumentService.create(
                "FUND1", "Example fund", AssetClass.INVESTMENT_FUND,
                "BRL", null, null, null, null, null, null));

        when(repository.saveAndFlush(any(InvestmentInstrument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        var fund = instrumentService.create(
                "FUND2", "Example fund", AssetClass.INVESTMENT_FUND,
                "BRL", null, null, null, null, null, FundType.MULTIMARKET);
        assertEquals(FundType.MULTIMARKET, fund.getFundType());
    }

    @Test
    void shouldRejectUnsupportedCurrency() {
        assertThrows(IllegalArgumentException.class, () ->
                instrumentService.create(
                        "PETR4", "Petrobras PN", AssetClass.EQUITY,
                        "ZZZ", null, "Petrobras", "B3", null));
    }
}
