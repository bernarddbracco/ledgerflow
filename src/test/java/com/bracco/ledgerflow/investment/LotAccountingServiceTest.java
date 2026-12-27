package com.bracco.ledgerflow.investment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.user.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LotAccountingServiceTest {

    @Mock
    private InvestmentLotRepository lotRepository;

    @Mock
    private InvestmentLotAllocationRepository allocationRepository;

    @InjectMocks
    private LotAccountingService service;

    @Test
    void shouldAllocateSaleAcrossOldestLotsAndPersistExactCostBasis() {
        User owner = new User("Lot Owner", null);
        Portfolio portfolio = new Portfolio("Long Term", "long term", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "CDB-001", "cdb-001", "CDB", AssetClass.FIXED_INCOME,
                "BRL", null, "Bank", null, LocalDate.of(2030, 1, 1));

        InvestmentLot oldest = new InvestmentLot(purchase(
                owner, portfolio, instrument, "5", "10", "2026-01-01", "lot-buy-1"));
        InvestmentLot next = new InvestmentLot(purchase(
                owner, portfolio, instrument, "10", "12", "2026-02-01", "lot-buy-2"));

        InvestmentTransaction sale = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.SELL,
                new BigDecimal("8.00000000"), new BigDecimal("13.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("104.00000000"),
                new BigDecimal("104.00000000"), "BRL",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 2),
                "sell-1", "fingerprint");
        sale.setAllocationMethod(LotAllocationMethod.FIFO);

        when(allocationRepository.existsByInvestmentTransactionId(sale.getId())).thenReturn(false);
        when(lotRepository.findOpenLotsForUpdate(portfolio.getId(), instrument.getId()))
                .thenReturn(List.of(oldest, next));

        LotAccountingResult accounting = service.apply(sale);

        assertEquals(new BigDecimal("86.00000000"), accounting.longCostRemoved());
        assertEquals(new BigDecimal("0E-8"), accounting.shortProceeds());
        assertEquals(new BigDecimal("0E-8"), oldest.getQuantityRemaining());
        assertEquals(new BigDecimal("7.00000000"), next.getQuantityRemaining());
        assertEquals(new BigDecimal("84.00000000"), next.getRemainingCostBasis());

        ArgumentCaptor<InvestmentLotAllocation> captor =
                ArgumentCaptor.forClass(InvestmentLotAllocation.class);
        verify(allocationRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        List<InvestmentLotAllocation> allocations = captor.getAllValues();
        assertEquals(new BigDecimal("5.00000000"), allocations.get(0).getQuantity());
        assertEquals(new BigDecimal("50.00000000"), allocations.get(0).getAllocatedCostBasis());
        assertEquals(new BigDecimal("3.00000000"), allocations.get(1).getQuantity());
        assertEquals(new BigDecimal("36.00000000"), allocations.get(1).getAllocatedCostBasis());
        verify(lotRepository).flush();
        verify(allocationRepository).flush();
    }

    @Test
    void shouldPersistContractTermsOnTheNewPurchaseLot() {
        User owner = new User("Lot Owner", null);
        Portfolio portfolio = new Portfolio("Fixed Income", "fixed income", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "CDB-TERMS", "cdb-terms", "CDB with terms", AssetClass.FIXED_INCOME,
                "BRL", null, "Test Bank", null, LocalDate.of(2030, 1, 1));
        InvestmentTransaction purchase = purchase(
                owner, portfolio, instrument, "10", "100", "2026-12-26", "buy-terms");
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                " CDI ", new BigDecimal("110"), ContractedRateUnit.PERCENTAGE_OF_INDEX,
                LocalDate.of(2029, 12, 31), "BUSINESS_252", "BULLET");

        when(lotRepository.existsActivePurchaseLot(purchase.getId())).thenReturn(false);
        service.apply(purchase, terms);

        ArgumentCaptor<InvestmentLot> captor = ArgumentCaptor.forClass(InvestmentLot.class);
        verify(lotRepository).saveAndFlush(captor.capture());
        InvestmentLot lot = captor.getValue();
        assertEquals("CDI", lot.getIndexer());
        assertEquals(new BigDecimal("110"), lot.getContractedRate());
        assertEquals(ContractedRateUnit.PERCENTAGE_OF_INDEX, lot.getContractedRateUnit());
        assertEquals(LocalDate.of(2029, 12, 31), lot.getMaturityDate());
        assertEquals("BUSINESS_252", lot.getDayCountConvention());
        assertEquals("BULLET", lot.getAmortizationType());
    }

    @Test
    void shouldReturnPreviouslyPersistedAllocationCostWhenSaleIsReprocessed() {
        User owner = new User("Lot Owner", null);
        Portfolio portfolio = new Portfolio("Long Term", "long term", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "CDB-001", "cdb-001", "CDB", AssetClass.FIXED_INCOME,
                "BRL", null, "Bank", null, LocalDate.of(2030, 1, 1));
        InvestmentTransaction sale = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.SELL,
                new BigDecimal("1.00000000"), new BigDecimal("13.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("13.00000000"),
                new BigDecimal("13.00000000"), "BRL",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 2),
                "sell-replay", "fingerprint");

        when(allocationRepository.existsByInvestmentTransactionId(sale.getId())).thenReturn(true);
        when(allocationRepository.sumAllocatedCostBasis(sale.getId()))
                .thenReturn(new BigDecimal("9.25000000"));

        assertEquals(new BigDecimal("9.25000000"), service.apply(sale).longCostRemoved());
    }

    @Test
    void shouldCreateShortOpeningLotWhenSaleExceedsLongLots() {
        User owner = new User("Short Owner", null);
        Portfolio portfolio = new Portfolio("Trading", "trading", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        InvestmentTransaction sale = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.SELL,
                new BigDecimal("5.00000000"), new BigDecimal("10.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("50.00000000"),
                new BigDecimal("50.00000000"), "BRL",
                LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 29),
                "short-open-1", "fingerprint");
        sale.setAllocationMethod(LotAllocationMethod.FIFO);
        when(lotRepository.findOpenLotsForUpdate(portfolio.getId(), instrument.getId())).thenReturn(List.of());
        when(lotRepository.existsActiveShortOpeningLot(sale.getId())).thenReturn(false);

        LotAccountingResult result = service.apply(sale);

        assertEquals(new BigDecimal("0E-8"), result.longCostRemoved());
        assertEquals(new BigDecimal("50.00000000"), result.shortProceeds());
        ArgumentCaptor<InvestmentLot> captor = ArgumentCaptor.forClass(InvestmentLot.class);
        verify(lotRepository).saveAndFlush(captor.capture());
        assertEquals(InvestmentLotOrigin.SHORT_OPENING, captor.getValue().getOrigin());
        assertEquals(new BigDecimal("5.00000000"), captor.getValue().getQuantityRemaining());
        assertEquals(new BigDecimal("50.00000000"), captor.getValue().getRemainingCostBasis());
    }

    @Test
    void shouldConsumeLongLotsBeforeOpeningShortForExcessSale() {
        User owner = new User("Short Owner", null);
        Portfolio portfolio = new Portfolio("Trading", "trading", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        InvestmentLot longLot = new InvestmentLot(purchase(
                owner, portfolio, instrument, "2", "10", "2026-12-20", "long-before-short"));
        InvestmentTransaction sale = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.SELL,
                new BigDecimal("5.00000000"), new BigDecimal("20.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("100.00000000"),
                new BigDecimal("100.00000000"), "BRL",
                LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 29),
                "short-cross-1", "fingerprint");
        sale.setAllocationMethod(LotAllocationMethod.FIFO);
        when(allocationRepository.existsByInvestmentTransactionId(sale.getId())).thenReturn(false);
        when(lotRepository.findOpenLotsForUpdate(portfolio.getId(), instrument.getId()))
                .thenReturn(List.of(longLot));
        when(lotRepository.existsActiveShortOpeningLot(sale.getId())).thenReturn(false);

        LotAccountingResult result = service.apply(sale);

        assertEquals(new BigDecimal("20.00000000"), result.longCostRemoved());
        assertEquals(new BigDecimal("60.00000000"), result.shortProceeds());
        assertEquals(new BigDecimal("0E-8"), longLot.getQuantityRemaining());
        ArgumentCaptor<InvestmentLot> captor = ArgumentCaptor.forClass(InvestmentLot.class);
        verify(lotRepository).saveAndFlush(captor.capture());
        assertEquals(new BigDecimal("3.00000000"), captor.getValue().getQuantityRemaining());
        assertEquals(new BigDecimal("60.00000000"), captor.getValue().getRemainingCostBasis());
    }

    @Test
    void shouldCoverShortLotsBeforeCreatingAnyLongPurchaseLot() {
        User owner = new User("Short Owner", null);
        Portfolio portfolio = new Portfolio("Trading", "trading", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        InvestmentTransaction sale = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.SELL,
                new BigDecimal("5.00000000"), new BigDecimal("10.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("50.00000000"),
                new BigDecimal("50.00000000"), "BRL",
                LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 29),
                "short-open-2", "fingerprint");
        InvestmentLot shortLot = InvestmentLot.shortOpening(
                sale, new BigDecimal("5.00000000"), new BigDecimal("50.00000000"));
        InvestmentTransaction cover = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.BUY,
                new BigDecimal("3.00000000"), new BigDecimal("8.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("24.00000000"),
                new BigDecimal("24.00000000"), "BRL",
                LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 29),
                "short-cover-1", "fingerprint");

        when(allocationRepository.existsByInvestmentTransactionId(cover.getId())).thenReturn(false);
        when(lotRepository.findOpenShortLotsForUpdate(portfolio.getId(), instrument.getId()))
                .thenReturn(List.of(shortLot));

        LotAccountingResult result = service.apply(cover);

        assertEquals(new BigDecimal("30.00000000"), result.shortProceeds());
        assertEquals(new BigDecimal("2.00000000"), shortLot.getQuantityRemaining());
        assertEquals(new BigDecimal("20.00000000"), shortLot.getRemainingCostBasis());
        verify(lotRepository, never()).saveAndFlush(any(InvestmentLot.class));
    }

    @Test
    void shouldCreateLongLotForPurchaseQuantityLeftAfterCoveringShortPosition() {
        User owner = new User("Short Owner", null);
        Portfolio portfolio = new Portfolio("Trading", "trading", null, "BRL", owner);
        InvestmentInstrument instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        InvestmentTransaction openingSale = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.SELL,
                new BigDecimal("5.00000000"), new BigDecimal("10.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("50.00000000"),
                new BigDecimal("50.00000000"), "BRL",
                LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 29),
                "short-open-mixed", "fingerprint");
        InvestmentLot shortLot = InvestmentLot.shortOpening(
                openingSale, new BigDecimal("5.00000000"), new BigDecimal("50.00000000"));
        InvestmentTransaction coverAndBuy = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.BUY,
                new BigDecimal("7.00000000"), new BigDecimal("10.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("70.00000000"),
                new BigDecimal("70.00000000"), "BRL",
                LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 29),
                "short-cover-and-buy", "fingerprint");

        when(allocationRepository.sumAllocatedCostBasis(coverAndBuy.getId()))
                .thenReturn(BigDecimal.ZERO.setScale(8));
        when(allocationRepository.sumAllocatedQuantity(coverAndBuy.getId()))
                .thenReturn(BigDecimal.ZERO.setScale(8));
        when(lotRepository.findOpenShortLotsForUpdate(portfolio.getId(), instrument.getId()))
                .thenReturn(List.of(shortLot));
        when(lotRepository.existsActivePurchaseLot(coverAndBuy.getId())).thenReturn(false);

        LotAccountingResult result = service.apply(coverAndBuy);

        assertEquals(new BigDecimal("50.00000000"), result.shortProceeds());
        assertEquals(BigDecimal.ZERO.setScale(8), shortLot.getQuantityRemaining());
        ArgumentCaptor<InvestmentLot> captor = ArgumentCaptor.forClass(InvestmentLot.class);
        verify(lotRepository).saveAndFlush(captor.capture());
        assertEquals(new BigDecimal("2.00000000"), captor.getValue().getQuantityOriginal());
        assertEquals(new BigDecimal("20.00000000"), captor.getValue().getOriginalCostBasis());
    }

    private InvestmentTransaction purchase(
            User owner, Portfolio portfolio, InvestmentInstrument instrument,
            String quantity, String unitPrice, String date, String key) {
        BigDecimal q = new BigDecimal(quantity).setScale(8);
        BigDecimal price = new BigDecimal(unitPrice).setScale(8);
        BigDecimal gross = q.multiply(price).setScale(8);
        return new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.BUY,
                q, price, BigDecimal.ZERO.setScale(8), gross, gross, "BRL",
                LocalDate.parse(date), LocalDate.parse(date), key, "fingerprint-" + key);
    }
}
