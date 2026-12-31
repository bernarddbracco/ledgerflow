package com.bracco.ledgerflow.fund;

import static org.assertj.core.api.Assertions.assertThat;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.account.AccountType;
import com.bracco.ledgerflow.institution.FinancialInstitution;
import com.bracco.ledgerflow.institution.FinancialInstitutionRepository;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.FundType;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorRepository;
import com.bracco.ledgerflow.investor.InvestorType;
import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.investment.InvestmentTransactionRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.LedgerFlowUserDetails;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "app.outbox.publisher.enabled=false",
        "spring.liquibase.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@Transactional
class FundIncomeEventControllerIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired FundIncomeEventController controller;
    @Autowired UserRepository users;
    @Autowired PortfolioRepository portfolios;
    @Autowired AccountRepository accounts;
    @Autowired FinancialInstitutionRepository institutions;
    @Autowired InvestmentInstrumentRepository instruments;
    @Autowired InvestmentTransactionRepository transactions;
    @Autowired InvestmentLotRepository lots;
    @Autowired InvestorRepository investors;
    @Autowired JdbcTemplate jdbc;

    @Test
    void shouldCalculateFundProceedsByTotalPuAndPreserveActualTaxAndLotPrincipal() {
        User owner = users.saveAndFlush(new User("Fund income owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Fund income portfolio", "fund income event", null, "BRL", owner));
        Investor investor = investors.saveAndFlush(new Investor(
                owner, InvestorType.INDIVIDUAL, "Fund income investor", "fund income investor",
                null, null, null));
        jdbc.update("UPDATE public.portfolios SET investor_id = ? WHERE id = ?",
                investor.getId(), portfolio.getId());
        FinancialInstitution institution = institutions.findByCatalogKey("OTHER")
                .orElseThrow(() -> new AssertionError("Liquibase must provision OTHER"));
        Account account = accounts.saveAndFlush(new Account(
                "FUND-" + UUID.randomUUID(), "Fund income settlement",
                BigDecimal.ZERO.setScale(2), owner, institution, "BRL", AccountType.CHECKING));
        InvestmentInstrument instrument = instruments.saveAndFlush(new InvestmentInstrument(
                "FND-" + UUID.randomUUID().toString().substring(0, 8),
                "fnd-" + UUID.randomUUID().toString().substring(0, 8),
                "Fund income test", AssetClass.INVESTMENT_FUND,
                "BRL", null, "Administrator", null, null, null, FundType.OTHER));
        InvestmentTransaction purchase = transactions.saveAndFlush(new InvestmentTransaction(
                owner, portfolio, instrument, account, InvestmentTransactionSide.BUY,
                new BigDecimal("100.00000000"), new BigDecimal("10.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("1000.00000000"),
                new BigDecimal("1000.00000000"), "BRL",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2),
                "fund-income-purchase-" + UUID.randomUUID(), "fund-income-purchase-fingerprint"));
        InvestmentLot lot = lots.saveAndFlush(new InvestmentLot(purchase));

        jdbc.update("""
                INSERT INTO public.fund_tax_rules (
                    id, instrument_id, version_number, effective_from, come_cotas_enabled,
                    iof_enabled, income_tax_rate, tax_regime, source_type, review_status, created_by
                ) VALUES (?, ?, 1, ?, true, true, 0.225, 'REGRESSIVE', 'MANUAL', 'CONFIRMED', ?)
                """, UUID.randomUUID(), instrument.getId(), LocalDate.of(2026, 1, 1), owner.getId());
        jdbc.update("""
                INSERT INTO public.investment_lot_tax_adjustments (
                    id, owner_id, investment_lot_id, adjustment_date, adjustment_type,
                    amount, reason, created_by
                ) VALUES (?, ?, ?, ?, 'COME_COTAS_CREDIT', ?, ?, ?)
                """, UUID.randomUUID(), owner.getId(), lot.getId(), LocalDate.of(2026, 12, 15),
                new BigDecimal("1.00"), "Previously paid come-cotas", owner.getId());

        var request = new FundIncomeEventController.CreateFundIncomeEventRequest(
                instrument.getId(), FundIncomeEventController.FundIncomeEventType.DISTRIBUTION,
                "Rendimento e amortização", LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9),
                LocalDate.of(2026, 12, 20), "BRL",
                new BigDecimal("0.50"), new BigDecimal("0.20"), new BigDecimal("0.30"),
                null, null,
                List.of(new FundIncomeEventController.ManualTaxInput(
                        portfolio.getId(), new BigDecimal("1.00"), BigDecimal.ZERO,
                        "Valor real informado pela corretora", "broker-statement.pdf")));
        var principal = new LedgerFlowUserDetails(owner.getId(), "fund-income@example.com", "unused", true);

        Map<String, Object> first = controller.create(request, principal, "fund-income-idempotency-001");
        UUID eventId = (UUID) first.get("id");
        Map<String, Object> second = controller.create(request, principal, "fund-income-idempotency-001");

        assertThat(second.get("id")).isEqualTo(eventId);
        assertThat(jdbc.queryForObject(
                "SELECT quantity_remaining FROM public.investment_lots WHERE id = ?",
                BigDecimal.class, lot.getId())).isEqualByComparingTo("100.00000000");
        assertThat(jdbc.queryForObject(
                "SELECT remaining_cost_basis FROM public.investment_lots WHERE id = ?",
                BigDecimal.class, lot.getId())).isEqualByComparingTo("970.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT SUM(signed_amount) FROM public.portfolio_cash_ledger_entries
                 WHERE owner_id = ? AND portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, owner.getId(), portfolio.getId(), instrument.getId()))
                .isEqualByComparingTo("49.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT actual_income_tax FROM public.fund_income_event_portfolios
                 WHERE event_id = ? AND portfolio_id = ?
                """, BigDecimal.class, eventId, portfolio.getId())).isEqualByComparingTo("1.00");
        assertThat(jdbc.queryForObject("""
                SELECT calculated_income_tax FROM public.fund_income_event_portfolios
                 WHERE event_id = ? AND portfolio_id = ?
                """, BigDecimal.class, eventId, portfolio.getId())).isEqualByComparingTo("1.88000000");
        assertThat(jdbc.queryForObject("""
                SELECT calculated_iof FROM public.fund_income_event_portfolios
                 WHERE event_id = ? AND portfolio_id = ?
                """, BigDecimal.class, eventId, portfolio.getId())).isEqualByComparingTo("7.20000000");
        assertThat(jdbc.queryForObject("""
                SELECT come_cotas_credit FROM public.fund_income_event_portfolios
                 WHERE event_id = ? AND portfolio_id = ?
                """, BigDecimal.class, eventId, portfolio.getId())).isEqualByComparingTo("1.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.portfolio_cash_ledger_entries
                 WHERE owner_id = ? AND portfolio_id = ? AND instrument_id = ?
                """, Integer.class, owner.getId(), portfolio.getId(), instrument.getId())).isEqualTo(3);
    }
}
