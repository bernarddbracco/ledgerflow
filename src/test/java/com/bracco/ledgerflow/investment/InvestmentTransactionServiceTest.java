package com.bracco.ledgerflow.investment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.outbox.OutboxEventService;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InvestmentTransactionServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PortfolioRepository portfolioRepository;

    @Mock
    private InvestmentInstrumentRepository instrumentRepository;

    @Mock
    private InvestmentTransactionRepository transactionRepository;

    @Mock
    private InvestmentLotRepository lotRepository;

    @Mock
    private OutboxEventService outboxEventService;

    @InjectMocks
    private InvestmentTransactionService transactionService;

    private User owner;
    private Portfolio portfolio;
    private InvestmentInstrument instrument;
    private final LocalDate tradeDate = LocalDate.of(2026, 12, 26);
    private final LocalDate settlementDate = LocalDate.of(2026, 12, 29);

    @BeforeEach
    void setUp() {
        owner = new User("Investment Owner", null);
        portfolio = new Portfolio("Long Term", "long term", null, "BRL", owner);
        instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);

        lenient().when(userRepository.findByIdForUpdate(owner.getId())).thenReturn(Optional.of(owner));
        lenient().when(portfolioRepository.findByIdAndOwnerIdForUpdate(portfolio.getId(), owner.getId()))
                .thenReturn(Optional.of(portfolio));
        lenient().when(instrumentRepository.findByIdForUpdate(instrument.getId()))
                .thenReturn(Optional.of(instrument));
    }

    @Test
    void shouldIncrementBusinessRevisionWhenTransactionIsCorrected() {
        InvestmentTransaction transaction = new InvestmentTransaction(
                owner, portfolio, instrument, InvestmentTransactionSide.BUY,
                new BigDecimal("10.00000000"), new BigDecimal("20.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("200.00000000"),
                new BigDecimal("200.00000000"), "BRL",
                tradeDate, settlementDate, "correction-revision", "fingerprint");

        transaction.correct(
                InvestmentTransactionSide.SELL,
                new BigDecimal("3.00000000"),
                new BigDecimal("25.00000000"),
                new BigDecimal("1.00000000"),
                new BigDecimal("75.00000000"),
                new BigDecimal("74.00000000"),
                tradeDate.plusDays(1),
                settlementDate.plusDays(1),
                LotAllocationMethod.FIFO);

        assertEquals(2, transaction.getRevision());
        assertEquals(InvestmentTransactionSide.SELL, transaction.getSide());
        assertEquals(new BigDecimal("3.00000000"), transaction.getQuantity());
        assertEquals(new BigDecimal("74.00000000"), transaction.getNetAmount());
        assertEquals(LotAllocationMethod.FIFO, transaction.getAllocationMethod());
    }

    @Test
    void shouldCreateBuyTransactionAndPublishOutboxEvent() {
        when(transactionRepository.findByOwnerIdAndIdempotencyKey(owner.getId(), "buy-001"))
                .thenReturn(Optional.empty());
        AtomicReference<InvestmentTransaction> saved = new AtomicReference<>();
        when(transactionRepository.saveAndFlush(any(InvestmentTransaction.class)))
                .thenAnswer(invocation -> {
                    InvestmentTransaction transaction = invocation.getArgument(0);
                    saved.set(transaction);
                    return transaction;
                });
        when(transactionRepository.findByIdAndOwnerId(any(), org.mockito.ArgumentMatchers.eq(owner.getId())))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));

        InvestmentTransactionResult result = transactionService.create(
                portfolio.getId(), instrument.getId(), InvestmentTransactionSide.BUY,
                new BigDecimal("10"), new BigDecimal("20.50"), new BigDecimal("1.25"),
                tradeDate, settlementDate, owner, "buy-001");

        assertFalse(result.replayed());
        assertEquals(new BigDecimal("205.00000000"), result.transaction().getGrossAmount());
        assertEquals(new BigDecimal("206.25000000"), result.transaction().getNetAmount());
        assertEquals("BRL", result.transaction().getCurrency());
        verify(outboxEventService).recordInvestmentTransactionCreated(result.transaction(), null);
    }

    @Test
    void shouldApplyFuturesPointValueToGrossAmount() {
        InvestmentInstrument future = new InvestmentInstrument(
                "WINFUT", "winfut", "Mini index future", AssetClass.FUTURES,
                "BRL", null, "B3", "B3", null, new BigDecimal("0.20"), null);
        when(instrumentRepository.findByIdForUpdate(future.getId())).thenReturn(Optional.of(future));
        when(transactionRepository.findByOwnerIdAndIdempotencyKey(owner.getId(), "future-001"))
                .thenReturn(Optional.empty());
        AtomicReference<InvestmentTransaction> saved = new AtomicReference<>();
        when(transactionRepository.saveAndFlush(any(InvestmentTransaction.class)))
                .thenAnswer(invocation -> {
                    InvestmentTransaction transaction = invocation.getArgument(0);
                    saved.set(transaction);
                    return transaction;
                });
        when(transactionRepository.findByIdAndOwnerId(any(), org.mockito.ArgumentMatchers.eq(owner.getId())))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));

        InvestmentTransactionResult result = transactionService.create(
                portfolio.getId(), future.getId(), InvestmentTransactionSide.BUY,
                new BigDecimal("2"), new BigDecimal("100"), BigDecimal.ZERO,
                tradeDate, settlementDate, owner, "future-001");

        assertEquals(new BigDecimal("40.00000000"), result.transaction().getGrossAmount());
        verify(outboxEventService).recordInvestmentTransactionCreated(result.transaction(), null);
    }

    @Test
    void shouldReplaySameIdempotencyKeyWithoutPublishingAnotherEvent() {
        AtomicReference<InvestmentTransaction> saved = new AtomicReference<>();
        when(transactionRepository.findByOwnerIdAndIdempotencyKey(owner.getId(), "buy-replay"))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));
        when(transactionRepository.saveAndFlush(any(InvestmentTransaction.class)))
                .thenAnswer(invocation -> {
                    InvestmentTransaction transaction = invocation.getArgument(0);
                    saved.set(transaction);
                    return transaction;
                });
        when(transactionRepository.findByIdAndOwnerId(any(), org.mockito.ArgumentMatchers.eq(owner.getId())))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));

        InvestmentTransactionResult first = transactionService.create(
                portfolio.getId(), instrument.getId(), InvestmentTransactionSide.BUY,
                new BigDecimal("10"), new BigDecimal("20"), BigDecimal.ZERO,
                tradeDate, settlementDate, owner, "buy-replay");
        InvestmentTransactionResult replay = transactionService.create(
                portfolio.getId(), instrument.getId(), InvestmentTransactionSide.BUY,
                new BigDecimal("10"), new BigDecimal("20"), BigDecimal.ZERO,
                tradeDate, settlementDate, owner, "buy-replay");

        assertFalse(first.replayed());
        assertTrue(replay.replayed());
        assertEquals(first.transaction().getId(), replay.transaction().getId());
        verify(outboxEventService, times(1)).recordInvestmentTransactionCreated(any(), nullable(FixedIncomeContractTerms.class));
    }

    @Test
    void shouldPublishFixedIncomeContractTermsWithPurchaseEvent() {
        InvestmentInstrument fixedIncome = new InvestmentInstrument(
                "CDB-TEST", "cdb-test", "CDB Test", AssetClass.FIXED_INCOME,
                "BRL", null, "Test Bank", null, null);
        when(instrumentRepository.findByIdForUpdate(fixedIncome.getId())).thenReturn(Optional.of(fixedIncome));
        when(transactionRepository.findByOwnerIdAndIdempotencyKey(owner.getId(), "buy-fixed-001"))
                .thenReturn(Optional.empty());
        AtomicReference<InvestmentTransaction> saved = new AtomicReference<>();
        when(transactionRepository.saveAndFlush(any(InvestmentTransaction.class)))
                .thenAnswer(invocation -> {
                    InvestmentTransaction transaction = invocation.getArgument(0);
                    saved.set(transaction);
                    return transaction;
                });
        when(transactionRepository.findByIdAndOwnerId(any(), org.mockito.ArgumentMatchers.eq(owner.getId())))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "CDI", new BigDecimal("110"), ContractedRateUnit.PERCENTAGE_OF_INDEX,
                LocalDate.of(2029, 12, 31), "BUSINESS_252", "BULLET");

        InvestmentTransactionResult result = transactionService.create(
                portfolio.getId(), fixedIncome.getId(), InvestmentTransactionSide.BUY,
                new BigDecimal("10"), new BigDecimal("100"), BigDecimal.ZERO,
                tradeDate, settlementDate, owner, "buy-fixed-001", null, terms);

        assertFalse(result.replayed());
        verify(outboxEventService).recordInvestmentTransactionCreated(result.transaction(), terms);
    }

    @Test
    void shouldRejectFixedIncomeTermsWhenRateUnitIsMissing() {
        FixedIncomeContractTerms terms = new FixedIncomeContractTerms(
                "CDI", new BigDecimal("110"), null, null, null, null);
        assertThrows(IllegalArgumentException.class, () -> transactionService.create(
                portfolio.getId(), instrument.getId(), InvestmentTransactionSide.BUY,
                new BigDecimal("1"), new BigDecimal("10"), BigDecimal.ZERO,
                tradeDate, settlementDate, owner, "bad-fixed-terms", null, terms));
    }

    @Test
    void shouldRequireExactConfirmationWhenSaleExceedsAvailablePosition() {
        when(transactionRepository.findByOwnerIdAndIdempotencyKey(owner.getId(), "sell-001"))
                .thenReturn(Optional.empty());
        when(transactionRepository.calculateNetQuantity(
                portfolio.getId(), instrument.getId(),
                InvestmentTransactionStatus.CONFIRMED, InvestmentTransactionSide.BUY))
                .thenReturn(new BigDecimal("2.00000000"));

        ShortSellingConfirmationRequiredException exception = assertThrows(
                ShortSellingConfirmationRequiredException.class,
                () -> transactionService.create(
                        portfolio.getId(), instrument.getId(), InvestmentTransactionSide.SELL,
                        new BigDecimal("3"), new BigDecimal("20"), BigDecimal.ZERO,
                        tradeDate, settlementDate, owner, "sell-001"));

        assertEquals(new BigDecimal("2.00000000"), exception.getAvailableQuantity());
        assertEquals(new BigDecimal("3.00000000"), exception.getRequestedQuantity());
        assertEquals(new BigDecimal("1.00000000"), exception.getShortQuantity());
        verify(transactionRepository, never()).saveAndFlush(any());
        verify(outboxEventService, never()).recordInvestmentTransactionCreated(any(), isNull());
    }

    @Test
    void shouldCreateShortSaleWhenExactShortQuantityIsConfirmed() {
        when(transactionRepository.findByOwnerIdAndIdempotencyKey(owner.getId(), "sell-confirmed"))
                .thenReturn(Optional.empty());
        when(transactionRepository.calculateNetQuantity(
                portfolio.getId(), instrument.getId(),
                InvestmentTransactionStatus.CONFIRMED, InvestmentTransactionSide.BUY))
                .thenReturn(new BigDecimal("2.00000000"));
        AtomicReference<InvestmentTransaction> saved = new AtomicReference<>();
        when(transactionRepository.saveAndFlush(any(InvestmentTransaction.class)))
                .thenAnswer(invocation -> {
                    InvestmentTransaction transaction = invocation.getArgument(0);
                    saved.set(transaction);
                    return transaction;
                });
        when(transactionRepository.findByIdAndOwnerId(any(), org.mockito.ArgumentMatchers.eq(owner.getId())))
                .thenAnswer(invocation -> Optional.ofNullable(saved.get()));

        InvestmentTransactionResult result = transactionService.create(
                portfolio.getId(), instrument.getId(), InvestmentTransactionSide.SELL,
                new BigDecimal("3"), new BigDecimal("20"), BigDecimal.ZERO,
                tradeDate, settlementDate, owner, "sell-confirmed", LotAllocationMethod.FIFO, null,
                new BigDecimal("1.00000000"));

        assertFalse(result.replayed());
        assertEquals(new BigDecimal("60.00000000"), result.transaction().getNetAmount());
        verify(outboxEventService).recordInvestmentTransactionCreated(result.transaction(), null);
    }

    @Test
    void shouldIncludeLegacyOpeningHoldingsWhenCalculatingAvailableQuantity() {
        when(transactionRepository.findByOwnerIdAndIdempotencyKey(owner.getId(), "sell-legacy"))
                .thenReturn(Optional.empty());
        Instant baselineAt = Instant.parse("2026-12-01T00:00:00Z");
        when(lotRepository.findLegacyOpeningBaselineAt(portfolio.getId(), instrument.getId()))
                .thenReturn(baselineAt);
        when(transactionRepository.calculateNetQuantityAfter(
                portfolio.getId(), instrument.getId(), InvestmentTransactionStatus.CONFIRMED,
                InvestmentTransactionSide.BUY, baselineAt)).thenReturn(BigDecimal.ZERO);
        when(lotRepository.sumLegacyOpeningQuantity(portfolio.getId(), instrument.getId()))
                .thenReturn(new BigDecimal("10.00000000"));

        ShortSellingConfirmationRequiredException exception = assertThrows(
                ShortSellingConfirmationRequiredException.class,
                () -> transactionService.create(
                        portfolio.getId(), instrument.getId(), InvestmentTransactionSide.SELL,
                        new BigDecimal("12"), new BigDecimal("20"), BigDecimal.ZERO,
                        tradeDate, settlementDate, owner, "sell-legacy"));

        assertEquals(new BigDecimal("10.00000000"), exception.getAvailableQuantity());
        assertEquals(new BigDecimal("2.00000000"), exception.getShortQuantity());
    }

    @Test
    void shouldRejectSettlementDateBeforeTradeDate() {
        assertThrows(IllegalArgumentException.class, () ->
                transactionService.create(
                        portfolio.getId(), instrument.getId(), InvestmentTransactionSide.BUY,
                        new BigDecimal("1"), new BigDecimal("10"), BigDecimal.ZERO,
                        settlementDate, tradeDate, owner, "invalid-date"));
    }
}
