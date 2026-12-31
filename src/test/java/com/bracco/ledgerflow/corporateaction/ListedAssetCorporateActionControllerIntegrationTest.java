package com.bracco.ledgerflow.corporateaction;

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
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.investment.InvestmentTransactionRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionService;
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
class ListedAssetCorporateActionControllerIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired ListedAssetCorporateActionController controller;
    @Autowired UserRepository users;
    @Autowired InvestorRepository investors;
    @Autowired PortfolioRepository portfolios;
    @Autowired AccountRepository accounts;
    @Autowired FinancialInstitutionRepository institutions;
    @Autowired InvestmentInstrumentRepository instruments;
    @Autowired InvestmentTransactionRepository transactions;
    @Autowired InvestmentTransactionService investmentTransactionService;
    @Autowired InvestmentLotRepository lots;
    @Autowired PortfolioPositionRepository positions;
    @Autowired JdbcTemplate jdbc;

    @Test
    void shouldCalculateDividendByAmountPerUnitAcrossAllOwnerPortfoliosAndBeIdempotent() {
        User owner = users.saveAndFlush(new User("Corporate action owner", null));
        InvestmentInstrument instrument = createListedInstrument();
        Holding first = createHolding(owner, instrument, "CA portfolio one", "100", "10");
        Holding second = createHolding(owner, instrument, "CA portfolio two", "200", "8");
        var request = new CreateListedAssetCorporateActionRequest(
                instrument.getId(), ListedAssetCorporateActionService.EventType.DIVIDEND,
                "Dividend per share", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10),
                LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 20), "BRL",
                new BigDecimal("0.50"), new BigDecimal("0.05"), new BigDecimal("15"),
                null, null);
        var principal = principal(owner);

        Map<String, Object> created = controller.create(principal, "listed-dividend-idempotency-001", request);
        UUID eventId = (UUID) created.get("id");
        Map<String, Object> repeated = controller.create(principal, "listed-dividend-idempotency-001", request);

        assertThat(repeated.get("id")).isEqualTo(eventId);
        assertThat(jdbc.queryForObject("""
                SELECT interest_percent FROM public.listed_asset_corporate_actions WHERE id = ?
                """, BigDecimal.class, eventId)).isEqualByComparingTo("15.000000");
        assertThat(jdbc.queryForObject("""
                SELECT interest_amount_per_unit FROM public.listed_asset_corporate_actions WHERE id = ?
                """, BigDecimal.class, eventId)).isEqualByComparingTo("0.07500000");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.listed_asset_corporate_action_portfolios
                 WHERE event_id = ?
                """, Integer.class, eventId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT SUM(eligible_quantity) FROM public.listed_asset_corporate_action_portfolios
                 WHERE event_id = ?
                """, BigDecimal.class, eventId)).isEqualByComparingTo("300.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT SUM(gross_amount) FROM public.listed_asset_corporate_action_portfolios
                 WHERE event_id = ?
                """, BigDecimal.class, eventId)).isEqualByComparingTo("150.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT SUM(tax_amount) FROM public.listed_asset_corporate_action_portfolios
                 WHERE event_id = ?
                """, BigDecimal.class, eventId)).isEqualByComparingTo("15.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT SUM(signed_amount) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, first.portfolio().getId(), instrument.getId()))
                .isEqualByComparingTo("45.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT SUM(signed_amount) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, second.portfolio().getId(), instrument.getId()))
                .isEqualByComparingTo("90.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.portfolio_cash_ledger_entries
                 WHERE owner_id = ? AND instrument_id = ?
                """, Integer.class, owner.getId(), instrument.getId())).isEqualTo(4);
        assertThat(jdbc.queryForObject("""
                SELECT quantity_remaining FROM public.investment_lots WHERE id = ?
                """, BigDecimal.class, first.lot().getId())).isEqualByComparingTo("100.00000000");
    }

    @Test
    void shouldApplyStockSplitByReplacingLotsAndPreservingTotalCostBasis() {
        User owner = users.saveAndFlush(new User("Stock split owner", null));
        InvestmentInstrument instrument = createListedInstrument();
        Holding holding = createHolding(owner, instrument, "Stock split portfolio", "100", "10");
        var request = request(
                instrument, ListedAssetCorporateActionService.EventType.SPLIT,
                "Two-for-one split", null, BigDecimal.ZERO,
                new BigDecimal("2"), null);

        Map<String, Object> created = controller.create(
                principal(owner), "listed-split-idempotency-001", request);
        UUID eventId = (UUID) created.get("id");

        assertThat(jdbc.queryForObject("""
                SELECT superseded_at IS NOT NULL FROM public.investment_lots WHERE id = ?
                """, Boolean.class, holding.lot().getId())).isTrue();
        Map<String, Object> activeLot = jdbc.queryForMap("""
                SELECT id, quantity_original, quantity_remaining, original_cost_basis,
                       remaining_cost_basis, acquisition_unit_price, origin,
                       parent_lot_id, corporate_action_event_id
                  FROM public.investment_lots
                 WHERE portfolio_id = ? AND instrument_id = ? AND superseded_at IS NULL
                """, holding.portfolio().getId(), instrument.getId());
        assertThat(activeLot.get("quantity_original")).isEqualTo(new BigDecimal("200.00000000"));
        assertThat(activeLot.get("quantity_remaining")).isEqualTo(new BigDecimal("200.00000000"));
        assertThat(activeLot.get("original_cost_basis")).isEqualTo(new BigDecimal("1000.00000000"));
        assertThat(activeLot.get("remaining_cost_basis")).isEqualTo(new BigDecimal("1000.00000000"));
        assertThat(activeLot.get("acquisition_unit_price")).isEqualTo(new BigDecimal("5.00000000"));
        assertThat(activeLot.get("origin")).isEqualTo("CORPORATE_ACTION");
        assertThat(activeLot.get("parent_lot_id")).isEqualTo(holding.lot().getId());
        assertThat(activeLot.get("corporate_action_event_id")).isEqualTo(eventId);

        PortfolioPosition position = positions.findByPortfolioIdAndInstrumentIdForUpdate(
                holding.portfolio().getId(), instrument.getId()).orElseThrow();
        assertThat(position.getQuantity()).isEqualByComparingTo("200.00000000");
        assertThat(position.getCostBasis()).isEqualByComparingTo("1000.00000000");
        assertThat(position.getAverageCost()).isEqualByComparingTo("5.00000000");
        var postSplitSale = investmentTransactionService.create(
                holding.portfolio().getId(), instrument.getId(), InvestmentTransactionSide.SELL,
                new BigDecimal("150"), new BigDecimal("6"), BigDecimal.ZERO,
                LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 17),
                owner, "listed-split-post-event-sale-001");
        assertThat(postSplitSale.transaction().getQuantity()).isEqualByComparingTo("150.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, Integer.class, holding.portfolio().getId(), instrument.getId())).isZero();
    }

    @Test
    void shouldReduceLotCostBasisForCapitalReductionAndRecordCash() {
        User owner = users.saveAndFlush(new User("Capital reduction owner", null));
        InvestmentInstrument instrument = createListedInstrument();
        Holding holding = createHolding(owner, instrument, "Capital reduction portfolio", "100", "10");
        var request = new CreateListedAssetCorporateActionRequest(
                instrument.getId(), ListedAssetCorporateActionService.EventType.CAPITAL_REDUCTION,
                "Return of capital", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10),
                LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 20), "BRL",
                new BigDecimal("2.00"), BigDecimal.ZERO, new BigDecimal("15"),
                null, null);

        Map<String, Object> created = controller.create(
                principal(owner), "listed-capital-reduction-idempotency-001", request);
        UUID eventId = (UUID) created.get("id");

        assertThat(jdbc.queryForObject("""
                SELECT interest_percent FROM public.listed_asset_corporate_actions WHERE id = ?
                """, BigDecimal.class, eventId)).isEqualByComparingTo("15.000000");
        assertThat(jdbc.queryForObject("""
                SELECT interest_amount_per_unit FROM public.listed_asset_corporate_actions WHERE id = ?
                """, BigDecimal.class, eventId)).isEqualByComparingTo("0.30000000");
        assertThat(jdbc.queryForObject("""
                SELECT gross_amount FROM public.listed_asset_corporate_action_portfolios WHERE event_id = ?
                """, BigDecimal.class, eventId)).isEqualByComparingTo("200.00000000");

        Map<String, Object> activeLot = jdbc.queryForMap("""
                SELECT quantity_remaining, remaining_cost_basis, origin,
                       parent_lot_id, corporate_action_event_id
                  FROM public.investment_lots
                 WHERE portfolio_id = ? AND instrument_id = ? AND superseded_at IS NULL
                """, holding.portfolio().getId(), instrument.getId());
        assertThat(activeLot.get("quantity_remaining")).isEqualTo(new BigDecimal("100.00000000"));
        assertThat(activeLot.get("remaining_cost_basis")).isEqualTo(new BigDecimal("830.00000000"));
        assertThat(activeLot.get("origin")).isEqualTo("CORPORATE_ACTION");
        assertThat(activeLot.get("parent_lot_id")).isEqualTo(holding.lot().getId());
        assertThat(activeLot.get("corporate_action_event_id")).isEqualTo(eventId);
        assertThat(jdbc.queryForObject("""
                SELECT remaining_cost_basis FROM public.investment_lots WHERE id = ?
                """, BigDecimal.class, holding.lot().getId())).isEqualByComparingTo("1000.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT SUM(signed_amount) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, holding.portfolio().getId(), instrument.getId()))
                .isEqualByComparingTo("200.00000000");
        PortfolioPosition position = positions.findByPortfolioIdAndInstrumentIdForUpdate(
                holding.portfolio().getId(), instrument.getId()).orElseThrow();
        assertThat(position.getCostBasis()).isEqualByComparingTo("830.00000000");
    }

    @Test
    void shouldRecordSubscriptionRightEntitlementWithoutChangingPositionOrCash() {
        User owner = users.saveAndFlush(new User("Subscription right owner", null));
        InvestmentInstrument instrument = createListedInstrument();
        Holding holding = createHolding(owner, instrument, "Subscription portfolio", "100", "10");
        var request = request(
                instrument, ListedAssetCorporateActionService.EventType.SUBSCRIPTION_RIGHT,
                "Subscription offer", null, BigDecimal.ZERO,
                new BigDecimal("0.10"), new BigDecimal("8.00"));

        Map<String, Object> created = controller.create(
                principal(owner), "listed-right-idempotency-001", request);
        UUID eventId = (UUID) created.get("id");

        assertThat(jdbc.queryForObject("""
                SELECT rights_quantity FROM public.listed_asset_corporate_action_portfolios
                 WHERE event_id = ? AND portfolio_id = ?
                """, BigDecimal.class, eventId, holding.portfolio().getId()))
                .isEqualByComparingTo("10.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT quantity FROM public.portfolio_positions
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, holding.portfolio().getId(), instrument.getId()))
                .isEqualByComparingTo("100.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, Integer.class, holding.portfolio().getId(), instrument.getId())).isZero();
    }

    @Test
    void shouldExerciseSubscriptionRightsAsBuyTransactionAndCashOutflowIdempotently() {
        User owner = users.saveAndFlush(new User("Subscription exercise owner", null));
        InvestmentInstrument instrument = createListedInstrument();
        Holding holding = createHolding(owner, instrument, "Subscription exercise portfolio", "100", "10");
        var eventRequest = request(
                instrument, ListedAssetCorporateActionService.EventType.SUBSCRIPTION_RIGHT,
                "Subscription offer", null, BigDecimal.ZERO,
                new BigDecimal("0.10"), new BigDecimal("8.00"));
        UUID eventId = (UUID) controller.create(
                principal(owner), "listed-right-exercise-event-001", eventRequest).get("id");

        ExerciseSubscriptionRightsRequest exerciseRequest = new ExerciseSubscriptionRightsRequest(
                holding.portfolio().getId(), new BigDecimal("5"), new BigDecimal("1.00"),
                LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 17));
        Map<String, Object> first = controller.exercise(
                principal(owner), eventId, "listed-right-exercise-idempotency-001", exerciseRequest);
        Map<String, Object> repeated = controller.exercise(
                principal(owner), eventId, "listed-right-exercise-idempotency-001", exerciseRequest);

        assertThat(repeated.get("id")).isEqualTo(eventId);
        assertThat((List<?>) first.get("subscriptionExercises")).hasSize(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.listed_asset_subscription_exercises
                 WHERE event_id = ? AND portfolio_id = ?
                """, Integer.class, eventId, holding.portfolio().getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT SUM(signed_amount) FROM public.portfolio_cash_ledger_entries
                 WHERE portfolio_id = ? AND instrument_id = ?
                """, BigDecimal.class, holding.portfolio().getId(), instrument.getId()))
                .isEqualByComparingTo("-41.00000000");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM public.investment_transactions
                 WHERE portfolio_id = ? AND instrument_id = ? AND trade_date = ?
                   AND side = 'BUY'
                """, Integer.class, holding.portfolio().getId(), instrument.getId(),
                LocalDate.of(2026, 12, 15))).isEqualTo(1);

        assertThatThrownBy(() -> controller.exercise(
                principal(owner), eventId, "listed-right-exercise-idempotency-002",
                new ExerciseSubscriptionRightsRequest(
                        holding.portfolio().getId(), new BigDecimal("6"), BigDecimal.ZERO,
                        LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 17))))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }

    private InvestmentInstrument createListedInstrument() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return instruments.saveAndFlush(new InvestmentInstrument(
                "EQ-" + suffix, "eq-" + suffix, "Listed equity " + suffix,
                AssetClass.EQUITY, "BRL", "B3", null, null, null, null, null));
    }

    private Holding createHolding(
            User owner, InvestmentInstrument instrument, String portfolioName,
            String quantityText, String unitPriceText) {
        String suffix = UUID.randomUUID().toString();
        Investor investor = investors.saveAndFlush(new Investor(
                owner, InvestorType.INDIVIDUAL, portfolioName + " Investor",
                portfolioName.toLowerCase().replace(' ', '-') + "-investor-" + suffix,
                null, null, null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio(portfolioName, portfolioName.toLowerCase().replace(' ', '-'), null, "BRL", owner, investor));
        FinancialInstitution institution = institutions.findByCatalogKey("OTHER")
                .orElseThrow(() -> new AssertionError("Liquibase must provision OTHER"));
        Account account = accounts.saveAndFlush(new Account(
                "CA-" + UUID.randomUUID(), "Corporate action settlement",
                BigDecimal.ZERO.setScale(2), owner, institution, "BRL", AccountType.CHECKING));
        BigDecimal quantity = new BigDecimal(quantityText).setScale(8);
        BigDecimal unitPrice = new BigDecimal(unitPriceText).setScale(8);
        BigDecimal gross = quantity.multiply(unitPrice).setScale(8);
        InvestmentTransaction purchase = transactions.saveAndFlush(new InvestmentTransaction(
                owner, portfolio, instrument, account, InvestmentTransactionSide.BUY,
                quantity, unitPrice, BigDecimal.ZERO.setScale(8), gross, gross, "BRL",
                LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 7),
                "ca-purchase-" + UUID.randomUUID(), "ca-purchase-fingerprint-" + UUID.randomUUID()));
        InvestmentLot lot = lots.saveAndFlush(new InvestmentLot(purchase));
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");
        position.apply(InvestmentTransactionSide.BUY, quantity, gross,
                UUID.randomUUID(), Instant.now());
        positions.saveAndFlush(position);
        return new Holding(portfolio, lot);
    }

    private CreateListedAssetCorporateActionRequest request(
            InvestmentInstrument instrument,
            ListedAssetCorporateActionService.EventType type,
            String nickname,
            BigDecimal amountPerUnit,
            BigDecimal taxPerUnit,
            BigDecimal quantityFactor,
            BigDecimal subscriptionPrice) {
        return new CreateListedAssetCorporateActionRequest(
                instrument.getId(), type, nickname,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10),
                LocalDate.of(2026, 12, 11),
                type == ListedAssetCorporateActionService.EventType.DIVIDEND
                        || type == ListedAssetCorporateActionService.EventType.JCP
                        || type == ListedAssetCorporateActionService.EventType.BONUS_CASH
                        || type == ListedAssetCorporateActionService.EventType.CAPITAL_REDUCTION
                        ? LocalDate.of(2026, 12, 20) : null,
                "BRL", amountPerUnit, taxPerUnit, quantityFactor, subscriptionPrice);
    }

    private LedgerFlowUserDetails principal(User owner) {
        return new LedgerFlowUserDetails(owner.getId(), "corporate-action@example.com", "unused", true);
    }

    private record Holding(Portfolio portfolio, InvestmentLot lot) { }
}
