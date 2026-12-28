package com.bracco.ledgerflow.lending;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.account.AccountType;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.lending.dto.CreateSecuritiesLendingRequest;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SecuritiesLendingServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PortfolioRepository portfolioRepository;
    @Mock private InvestmentInstrumentRepository instrumentRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private InvestmentLotRepository lotRepository;
    @Mock private SecuritiesLendingContractRepository contractRepository;

    @InjectMocks
    private SecuritiesLendingService service;

    private User owner;
    private Portfolio portfolio;
    private InvestmentInstrument instrument;
    private Account account;

    @BeforeEach
    void setUp() {
        owner = new User("Lending owner", null);
        portfolio = new Portfolio("Long term", "long term", null, "BRL", owner);
        instrument = new InvestmentInstrument(
                "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", null, "Petrobras", "B3", null);
        account = new Account(
                "SETTLEMENT-1", "Lending owner", new BigDecimal("1000.00"),
                owner, null, "BRL", AccountType.CHECKING);

        lenient().when(userRepository.findByIdForUpdate(owner.getId())).thenReturn(Optional.of(owner));
        lenient().when(portfolioRepository.findByIdAndOwnerIdForUpdate(portfolio.getId(), owner.getId()))
                .thenReturn(Optional.of(portfolio));
        lenient().when(instrumentRepository.findByIdForUpdate(instrument.getId()))
                .thenReturn(Optional.of(instrument));
        lenient().when(accountRepository.findByIdAndOwnerIdForUpdate(account.getId(), owner.getId()))
                .thenReturn(Optional.of(account));
    }

    @Test
    void shouldCreateLendContractWhenUnencumberedPositionIsSufficient() {
        InvestmentLot lot = org.mockito.Mockito.mock(InvestmentLot.class);
        when(lot.getQuantityRemaining()).thenReturn(new BigDecimal("100.00000000"));
        when(lotRepository.findOpenLotsForUpdate(portfolio.getId(), instrument.getId()))
                .thenReturn(List.of(lot));
        when(contractRepository.sumOpenLentQuantity(owner.getId(), portfolio.getId(), instrument.getId()))
                .thenReturn(new BigDecimal("10.00000000"));
        when(contractRepository.saveAndFlush(any(SecuritiesLendingContract.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SecuritiesLendingContract result = service.create(owner.getId(), request(
                LendingDirection.LEND, "20", "5.25", "110", LocalDate.of(2026, 12, 27), null));

        assertNotNull(result.getId());
        assertEquals(LendingDirection.LEND, result.getDirection());
        assertEquals(new BigDecimal("20.00000000"), result.getQuantity());
        assertEquals(new BigDecimal("5.25000000"), result.getAnnualFeeRate());
        assertEquals(new BigDecimal("110.00000000"), result.getCollateralPercent());
        assertEquals(SecuritiesLendingStatus.OPEN, result.getStatus());
        assertEquals(account, result.getSettlementAccount());
        verify(contractRepository).saveAndFlush(result);
    }

    @Test
    void shouldRejectLendQuantityAboveUnencumberedPosition() {
        InvestmentLot lot = org.mockito.Mockito.mock(InvestmentLot.class);
        when(lot.getQuantityRemaining()).thenReturn(new BigDecimal("100.00000000"));
        when(lotRepository.findOpenLotsForUpdate(portfolio.getId(), instrument.getId()))
                .thenReturn(List.of(lot));
        when(contractRepository.sumOpenLentQuantity(owner.getId(), portfolio.getId(), instrument.getId()))
                .thenReturn(new BigDecimal("85.00000000"));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.create(owner.getId(), request(
                        LendingDirection.LEND, "16", "5", null,
                        LocalDate.of(2026, 12, 27), null)));

        assertEquals("Lending quantity exceeds the available unencumbered position", exception.getMessage());
    }

    @Test
    void shouldAllowBorrowContractWithoutOwnedPositionLots() {
        when(contractRepository.saveAndFlush(any(SecuritiesLendingContract.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SecuritiesLendingContract result = service.create(owner.getId(), request(
                LendingDirection.BORROW, "50", "4.5", null,
                LocalDate.of(2026, 12, 27), null));

        assertEquals(LendingDirection.BORROW, result.getDirection());
        assertEquals(new BigDecimal("50.00000000"), result.getQuantity());
        verify(lotRepository, org.mockito.Mockito.never())
                .findOpenLotsForUpdate(portfolio.getId(), instrument.getId());
    }

    @Test
    void shouldRejectSettlementAccountWithDifferentCurrency() {
        Account usdAccount = new Account(
                "USD-1", "Lending owner", new BigDecimal("1000.00"),
                owner, null, "USD", AccountType.CHECKING);
        when(accountRepository.findByIdAndOwnerIdForUpdate(usdAccount.getId(), owner.getId()))
                .thenReturn(Optional.of(usdAccount));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.create(owner.getId(), new CreateSecuritiesLendingRequest(
                        portfolio.getId(), instrument.getId(), usdAccount.getId(), LendingDirection.BORROW,
                        new BigDecimal("10"), new BigDecimal("5"), null,
                        LocalDate.of(2026, 12, 27), null, null, null, null)));

        assertEquals("Settlement account currency must match the instrument currency", exception.getMessage());
    }

    @Test
    void shouldRejectUnsupportedAssetClass() {
        InvestmentInstrument bond = new InvestmentInstrument(
                "CDB-TEST", "cdb-test", "CDB Test", AssetClass.FIXED_INCOME,
                "BRL", null, "Bank", null, null);
        when(instrumentRepository.findByIdForUpdate(bond.getId())).thenReturn(Optional.of(bond));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.create(owner.getId(), new CreateSecuritiesLendingRequest(
                        portfolio.getId(), bond.getId(), account.getId(), LendingDirection.BORROW,
                        new BigDecimal("10"), new BigDecimal("5"), null,
                        LocalDate.of(2026, 12, 27), null, null, null, null)));

        assertEquals("Securities lending is currently supported for stocks and ETFs only", exception.getMessage());
    }

    @Test
    void shouldRejectEndDateBeforeStartDate() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.create(owner.getId(), request(
                        LendingDirection.BORROW, "10", "5", null,
                        LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 26))));

        assertEquals("End date cannot precede start date", exception.getMessage());
    }

    @Test
    void shouldRejectInactiveInstrument() {
        instrument.deactivate();

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.create(owner.getId(), request(
                        LendingDirection.BORROW, "10", "5", null,
                        LocalDate.of(2026, 12, 27), null)));

        assertEquals("Only active instruments can be lent or borrowed", exception.getMessage());
    }

    @Test
    void shouldCloseContractWithAuditableReason() {
        SecuritiesLendingContract contract = new SecuritiesLendingContract(
                owner, portfolio, instrument, account, LendingDirection.LEND,
                new BigDecimal("10.00000000"), new BigDecimal("5.00000000"), null,
                LocalDate.of(2026, 12, 27), null, null, null, null);
        UUID contractId = contract.getId();
        when(contractRepository.findByIdAndOwnerIdForUpdate(contractId, owner.getId()))
                .thenReturn(Optional.of(contract));
        when(contractRepository.saveAndFlush(contract)).thenReturn(contract);

        SecuritiesLendingContract closed = service.close(owner.getId(), contractId, "  Contract settled  ");

        assertEquals(SecuritiesLendingStatus.CLOSED, closed.getStatus());
        assertEquals("Contract settled", closed.getCloseReason());
        assertNotNull(closed.getClosedAt());
        verify(contractRepository).saveAndFlush(contract);
    }

    @Test
    void shouldRejectClosingContractWithoutReason() {
        UUID contractId = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class,
                () -> service.close(owner.getId(), contractId, "  "));
    }

    private CreateSecuritiesLendingRequest request(
            LendingDirection direction,
            String quantity,
            String annualFeeRate,
            String collateralPercent,
            LocalDate startDate,
            LocalDate endDate) {
        return new CreateSecuritiesLendingRequest(
                portfolio.getId(), instrument.getId(), account.getId(), direction,
                new BigDecimal(quantity), new BigDecimal(annualFeeRate),
                collateralPercent == null ? null : new BigDecimal(collateralPercent),
                startDate, endDate, "Counterparty", "CONTRACT-001", "Test contract");
    }
}
