package com.bracco.ledgerflow.bond;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.account.AccountType;
import com.bracco.ledgerflow.institution.FinancialInstitution;
import com.bracco.ledgerflow.institution.FinancialInstitutionRepository;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotOrigin;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.investment.InvestmentTransactionRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorRepository;
import com.bracco.ledgerflow.investor.InvestorType;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioPosition;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.LedgerFlowUserDetails;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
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
class BondPaymentEventControllerIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    @Autowired BondPaymentEventController controller;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired InvestorRepository investors;
    @Autowired InvestmentInstrumentRepository instruments;
    @Autowired PortfolioRepository portfolios;
    @Autowired InvestmentTransactionRepository transactions;
    @Autowired InvestmentLotRepository lots;
    @Autowired PortfolioPositionRepository positions;
    @Autowired AccountRepository accounts;
    @Autowired FinancialInstitutionRepository institutions;

    @Test
    void shouldRecordCouponCashAndAllowAuditedActualTaxOverride() {
        User owner = users.saveAndFlush(new User("Bond coupon owner", null));
        BondFixture fixture = createBond(owner, "BOND-COUPON", LocalDate.of(2027, 12, 31),
                LocalDate.of(2026, 6, 30), false);
        Holding holding = createHolding(owner, fixture.instrument(), "Bond coupon portfolio",
                new BigDecimal("100"), new BigDecimal("10"));

        CreateBondPaymentEventRequest request = new CreateBondPaymentEventRequest(
                fixture.instrument().getId(), fixture.couponId(),
                CreateBondPaymentEventRequest.EventType.COUPON, "June coupon",
                LocalDate.of(2026, 6, 30), new BigDecimal("0.50"), null, null,
                null, "STANDARD_REGRESSIVE");
        Map<String, Object> first = controller.create(
                principal(owner), "bond-coupon-idempotency-001", request);
        Map<String, Object> repeated = controller.create(
                principal(owner), "bond-coupon-idempotency-001", request);
        UUID eventId = (UUID) first.get("id");

        assertThat(repeated.get("id")).isEqualTo(eventId);
        assertThat((List<?>) first.get("portfolios")).hasSize(1);
        Map<String, Object> allocation = (Map<String, Object>) ((List<?>) first.get("portfolios")).getFirst();
        assertThat((BigDecimal) allocation.get("eligibleQuantity")).isEqualByComparingTo("100.00000000");
        assertThat((BigDecimal) allocation.get("interestAmount")).isEqualByComparingTo("50.00000000");
        assertThat((BigDecimal) allocation.get("calculatedIr")).isEqualByComparingTo("11.25000000");
        assertThat((BigDecimal) allocation.get("calculatedIof")).isEqualByComparingTo("0.00000000");
        assertThat((BigDecimal) allocation.get("netCashAmount")).isEqualByComparingTo("38.75000000");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.bond_payment_events
                 WHERE owner_id = ? AND instrument_id = ? AND payment_date = ?
                """, Integer.class, owner.getId(), fixture.instrument().getId(),
                LocalDate.of(2026, 6, 30))).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT SUM(signed_amount) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, holding.portfolio().getId(), fixture.instrument().getId()))
                .isEqualByComparingTo("38.75000000");

        Map<String, Object> overridden = controller.updateActualTax(
                principal(owner), eventId, holding.portfolio().getId(),
                new UpdateBondPaymentActualTaxRequest(
                        new BigDecimal("12.00"), BigDecimal.ZERO,
                        "BROKER_STATEMENT", "Tax amount confirmed by broker statement", "broker-statement-001.pdf"));
        Map<String, Object> overriddenAllocation =
                (Map<String, Object>) ((List<?>) overridden.get("portfolios")).getFirst();
        assertThat((BigDecimal) overriddenAllocation.get("calculatedIr")).isEqualByComparingTo("11.25000000");
        assertThat((BigDecimal) overriddenAllocation.get("actualIr")).isEqualByComparingTo("12.00000000");
        assertThat((BigDecimal) overriddenAllocation.get("netCashAmount")).isEqualByComparingTo("38.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT SUM(signed_amount) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, holding.portfolio().getId(), fixture.instrument().getId()))
                .isEqualByComparingTo("38.00000000");
        int taxEntriesAfterOverride = jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ? AND entry_type = 'TAX'
                """, Integer.class, holding.portfolio().getId(), fixture.instrument().getId());
        Map<String, Object> repeatedOverride = controller.updateActualTax(
                principal(owner), eventId, holding.portfolio().getId(),
                new UpdateBondPaymentActualTaxRequest(
                        new BigDecimal("12.00"), BigDecimal.ZERO,
                        "BROKER_STATEMENT", "Tax amount confirmed by broker statement", "broker-statement-001.pdf"));
        Map<String, Object> repeatedAllocation =
                (Map<String, Object>) ((List<?>) repeatedOverride.get("portfolios")).getFirst();
        assertThat((BigDecimal) repeatedAllocation.get("actualIr")).isEqualByComparingTo("12.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.bond_payment_event_tax_audit_history
                 WHERE event_id = ? AND portfolio_id = ?
                """, Integer.class, eventId, holding.portfolio().getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ? AND entry_type = 'TAX'
                """, Integer.class, holding.portfolio().getId(), fixture.instrument().getId()))
                .isEqualTo(taxEntriesAfterOverride);

        assertThatThrownBy(() -> controller.updateActualTax(
                principal(owner), eventId, holding.portfolio().getId(),
                new UpdateBondPaymentActualTaxRequest(
                        new BigDecimal("50.01"), BigDecimal.ZERO,
                        "BROKER_STATEMENT", "Invalid tax exceeds interest", "invalid-statement.pdf")))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }

    @Test
    void shouldReduceBondLotBasisOnAmortizationAndCloseItAtMaturity() {
        User owner = users.saveAndFlush(new User("Bond maturity owner", null));
        BondFixture fixture = createBond(owner, "BOND-MATURITY", LocalDate.of(2027, 12, 31),
                LocalDate.of(2026, 12, 31), false);
        Holding holding = createHolding(owner, fixture.instrument(), "Bond maturity portfolio",
                new BigDecimal("100"), new BigDecimal("10"));

        Map<String, Object> amortization = controller.create(
                principal(owner), "bond-amortization-idempotency-001",
                new CreateBondPaymentEventRequest(
                        fixture.instrument().getId(), null,
                        CreateBondPaymentEventRequest.EventType.AMORTIZATION, "Year-end amortization",
                        LocalDate.of(2026, 12, 31), new BigDecimal("0.40"), new BigDecimal("2.00"),
                        null, false, "STANDARD_REGRESSIVE"));
        Map<String, Object> amortizationPortfolio =
                (Map<String, Object>) ((List<?>) amortization.get("portfolios")).getFirst();
        assertThat((BigDecimal) amortizationPortfolio.get("principalAmortizedAmount"))
                .isEqualByComparingTo("200.00000000");
        assertThat((BigDecimal) amortizationPortfolio.get("interestAmount"))
                .isEqualByComparingTo("40.00000000");
        assertThat((BigDecimal) amortizationPortfolio.get("costBasisAfter"))
                .isEqualByComparingTo("800.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT remaining_cost_basis FROM public.investment_lots
                 WHERE portfolio_id = ? AND instrument_id = ? AND superseded_at IS NULL
                   AND origin = 'BOND_PAYMENT'
                """, BigDecimal.class, holding.portfolio().getId(), fixture.instrument().getId()))
                .isEqualByComparingTo("800.00000000");

        Map<String, Object> maturity = controller.create(
                principal(owner), "bond-maturity-idempotency-001",
                new CreateBondPaymentEventRequest(
                        fixture.instrument().getId(), null,
                        CreateBondPaymentEventRequest.EventType.MATURITY, "Final maturity redemption",
                        LocalDate.of(2027, 12, 31), null, null, new BigDecimal("8.50"),
                        false, "STANDARD_REGRESSIVE"));
        Map<String, Object> maturityPortfolio =
                (Map<String, Object>) ((List<?>) maturity.get("portfolios")).getFirst();
        assertThat((BigDecimal) maturityPortfolio.get("principalRedeemedAmount"))
                .isEqualByComparingTo("800.00000000");
        assertThat((BigDecimal) maturityPortfolio.get("interestAmount"))
                .isEqualByComparingTo("50.00000000");
        assertThat((BigDecimal) maturityPortfolio.get("quantityAfter")).isEqualByComparingTo("0.00000000");
        assertThat((BigDecimal) maturityPortfolio.get("costBasisAfter")).isEqualByComparingTo("0.00000000");
        assertThat(positions.findByPortfolioIdAndInstrumentIdForUpdate(
                holding.portfolio().getId(), fixture.instrument().getId()).orElseThrow().getQuantity())
                .isEqualByComparingTo("0.00000000");
        assertThat(lots.findAllActiveForReprocessing(holding.portfolio().getId(), fixture.instrument().getId()))
                .filteredOn(lot -> lot.getOrigin() == InvestmentLotOrigin.BOND_PAYMENT)
                .allMatch(lot -> lot.getQuantityRemaining().signum() == 0);
    }

    @Test
    void shouldCapitalizeReinvestedCouponInterestInsteadOfPostingItAsCash() {
        User owner = users.saveAndFlush(new User("Bond reinvestment owner", null));
        BondFixture fixture = createBond(owner, "BOND-REINVEST", LocalDate.of(2027, 12, 31),
                LocalDate.of(2026, 6, 30), true);
        Holding holding = createHolding(owner, fixture.instrument(), "Bond reinvestment portfolio",
                new BigDecimal("100"), new BigDecimal("10"));

        Map<String, Object> event = controller.create(
                principal(owner), "bond-reinvest-idempotency-001",
                new CreateBondPaymentEventRequest(
                        fixture.instrument().getId(), fixture.couponId(),
                        CreateBondPaymentEventRequest.EventType.COUPON, "Reinvested coupon",
                        LocalDate.of(2026, 6, 30), new BigDecimal("0.50"), null, null,
                        null, "STANDARD_REGRESSIVE"));
        Map<String, Object> allocation = (Map<String, Object>) ((List<?>) event.get("portfolios")).getFirst();

        assertThat(event.get("interestReincorporated")).isEqualTo(true);
        assertThat((BigDecimal) allocation.get("grossCashAmount")).isEqualByComparingTo("0.00000000");
        assertThat((BigDecimal) allocation.get("costBasisAfter")).isEqualByComparingTo("1050.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT SUM(signed_amount) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, holding.portfolio().getId(), fixture.instrument().getId()))
                .isEqualByComparingTo("-11.25000000");
        assertThat(jdbc.queryForObject("""
                SELECT remaining_cost_basis FROM public.investment_lots
                 WHERE portfolio_id = ? AND instrument_id = ? AND superseded_at IS NULL
                   AND origin = 'BOND_PAYMENT'
                """, BigDecimal.class, holding.portfolio().getId(), fixture.instrument().getId()))
                .isEqualByComparingTo("1050.00000000");
    }

    private BondFixture createBond(User owner, String codePrefix, LocalDate maturityDate,
            LocalDate couponDate, boolean interestReincorporated) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String code = codePrefix + "-" + suffix;
        InvestmentInstrument instrument = instruments.saveAndFlush(new InvestmentInstrument(
                code, code.toLowerCase(), "Bond " + code, AssetClass.FIXED_INCOME,
                "BRL", null, null, "B3", maturityDate, null, null));
        jdbc.update("""
                INSERT INTO public.bonds (
                    code, maturity_date, instrument_id, coupon_payments_per_year,
                    amortization_basis, issue_date, accrual_start_date
                ) VALUES (?, ?, ?, 2, 'ISSUE_VALUE', ?, ?)
                """, code, maturityDate, instrument.getId(),
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 1));
        UUID couponId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO public.bond_coupon_schedule (
                    id, code, maturity_date, coupon_number, payment_date,
                    amortization_percent, interest_reincorporated
                ) VALUES (?, ?, ?, 1, ?, 0, ?)
                """, couponId, code, maturityDate, couponDate, interestReincorporated);
        return new BondFixture(instrument, couponId);
    }

    private Holding createHolding(User owner, InvestmentInstrument instrument, String portfolioName,
            BigDecimal quantity, BigDecimal unitPrice) {
        Investor investor = createInvestor(owner, portfolioName);
        Portfolio portfolio = portfolios.saveAndFlush(new Portfolio(
                portfolioName, portfolioName.toLowerCase().replace(' ', '-'), null, "BRL", owner, investor));
        FinancialInstitution institution = institutions.findByCatalogKey("OTHER")
                .orElseThrow(() -> new AssertionError("Liquibase must provision OTHER"));
        Account account = accounts.saveAndFlush(new Account(
                "BOND-" + UUID.randomUUID(), "Bond settlement", BigDecimal.ZERO.setScale(2),
                owner, institution, "BRL", AccountType.CHECKING));
        BigDecimal gross = quantity.multiply(unitPrice).setScale(8);
        InvestmentTransaction purchase = transactions.saveAndFlush(new InvestmentTransaction(
                owner, portfolio, instrument, account, InvestmentTransactionSide.BUY,
                quantity.setScale(8), unitPrice.setScale(8), BigDecimal.ZERO.setScale(8),
                gross, gross, "BRL", LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 7),
                "bond-purchase-" + UUID.randomUUID(), "bond-purchase-fingerprint-" + UUID.randomUUID()));
        InvestmentLot lot = lots.saveAndFlush(new InvestmentLot(purchase));
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");
        position.apply(InvestmentTransactionSide.BUY, quantity, gross, UUID.randomUUID(), Instant.now());
        positions.saveAndFlush(position);
        return new Holding(portfolio, lot);
    }

    private LedgerFlowUserDetails principal(User owner) {
        return new LedgerFlowUserDetails(owner.getId(), "bond-event@example.com", "unused", true);
    }

    private record BondFixture(InvestmentInstrument instrument, UUID couponId) { }
    private record Holding(Portfolio portfolio, InvestmentLot lot) { }

    private Investor createInvestor(User owner, String portfolioName) {
        String normalized = portfolioName.toLowerCase().replace(' ', '-') + "-investor";
        return investors.saveAndFlush(new Investor(
                owner, InvestorType.INDIVIDUAL, portfolioName + " Investor",
                normalized, null, null, null));
    }
}
