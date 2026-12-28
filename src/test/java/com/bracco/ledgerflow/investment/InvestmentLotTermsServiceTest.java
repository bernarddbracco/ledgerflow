package com.bracco.ledgerflow.investment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bracco.ledgerflow.investment.dto.UpdateInvestmentLotTermsRequest;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.user.User;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class InvestmentLotTermsServiceTest {
    @Mock
    private InvestmentLotRepository lotRepository;
    @Mock
    private JdbcTemplate jdbcTemplate;

    private InvestmentLotTermsService service;
    private User owner;
    private Portfolio portfolio;
    private InvestmentInstrument instrument;
    private InvestmentLot lot;

    @BeforeEach
    void setUp() {
        service = new InvestmentLotTermsService(lotRepository, jdbcTemplate, new ObjectMapper());
        owner = new User("Terms Owner", null);
        portfolio = new Portfolio("Fixed Income", "fixed income", null, "BRL", owner);
        instrument = new InvestmentInstrument("CDB-01", "cdb-01", "CDB",
                AssetClass.FIXED_INCOME, "BRL", null, "Bank", null, null);
        var purchase = new InvestmentTransaction(owner, portfolio, instrument,
                InvestmentTransactionSide.BUY, new BigDecimal("10.00000000"),
                new BigDecimal("100.00000000"), BigDecimal.ZERO.setScale(8),
                new BigDecimal("1000.00000000"), new BigDecimal("1000.00000000"),
                "BRL", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2),
                "purchase-terms", "fingerprint");
        lot = new InvestmentLot(purchase);
        when(lotRepository.findByIdAndPortfolioIdAndOwnerIdForUpdate(
                lot.getId(), portfolio.getId(), owner.getId())).thenReturn(Optional.of(lot));
        lenient().when(lotRepository.saveAndFlush(any(InvestmentLot.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void shouldUpdateContractTermsAndAppendImmutableAuditSnapshot() {
        var request = new UpdateInvestmentLotTermsRequest(
                " cdi ", new BigDecimal("110.0000000000"),
                "PERCENTAGE_OF_INDEX", LocalDate.of(2029, 1, 1),
                "BUSINESS_252", "BULLET");

        InvestmentLot updated = service.update(portfolio.getId(), lot.getId(), owner, request);

        assertEquals("CDI", updated.getIndexer());
        assertEquals(new BigDecimal("110.0000000000"), updated.getContractedRate());
        assertEquals(ContractedRateUnit.PERCENTAGE_OF_INDEX, updated.getContractedRateUnit());
        assertEquals(LocalDate.of(2029, 1, 1), updated.getMaturityDate());
        assertEquals(new BigDecimal("1000.00000000"), updated.getOriginalCostBasis());
        assertEquals(new BigDecimal("10.00000000"), updated.getQuantityRemaining());
        verify(jdbcTemplate).update(any(String.class), eq(lot.getId()), eq(owner.getId()),
                any(String.class), any(String.class));
    }

    @Test
    void shouldPersistPreFixedRateAndOffshoreYieldConventionsInAudit() {
        var request = new UpdateInvestmentLotTermsRequest(
                "PREFIXED", null, null,
                LocalDate.of(2025, 12, 1), LocalDate.of(2026, 1, 1),
                LocalDate.of(2029, 1, 1), 2,
                new BigDecimal("12.7500000000"), "CALENDAR_DAYS", "LINEAR",
                "ACT_365", "PERIODIC_INTEREST");

        InvestmentLot updated = service.update(portfolio.getId(), lot.getId(), owner, request);

        assertEquals(new BigDecimal("12.7500000000"), updated.getPreFixedRatePercent());
        assertEquals("CALENDAR_DAYS", updated.getYieldDayBasis());
        assertEquals("LINEAR", updated.getYieldRateConvention());
        verify(jdbcTemplate).update(any(String.class), eq(lot.getId()), eq(owner.getId()),
                any(String.class), any(String.class));
    }

    @Test
    void shouldRejectRateWithoutExplicitUnitAndAvoidAuditWrite() {
        var request = new UpdateInvestmentLotTermsRequest(
                "CDI", new BigDecimal("110"), null, null, null, null);

        assertThrows(IllegalArgumentException.class,
                () -> service.update(portfolio.getId(), lot.getId(), owner, request));

        verify(lotRepository, never()).saveAndFlush(any());
        verify(jdbcTemplate, never()).update(any(String.class), any(), any(), any(), any());
    }

    @Test
    void shouldRejectMaturityBeforeAcquisition() {
        var request = new UpdateInvestmentLotTermsRequest(
                null, null, null, LocalDate.of(2025, 12, 31), null, null);

        assertThrows(IllegalArgumentException.class,
                () -> service.update(portfolio.getId(), lot.getId(), owner, request));

        verify(jdbcTemplate, never()).update(any(String.class), any(), any(), any(), any());
    }
}
