package com.bracco.ledgerflow.portfolio.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class HistoricalPositionSourceRepositoryIntegrationTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    private static final UUID OWNER = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID PORTFOLIO = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_PORTFOLIO = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID INSTRUMENT = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final UUID BUY_ID = UUID.fromString("40000000-0000-0000-0000-000000000001");
    private static final UUID SELL_ID = UUID.fromString("40000000-0000-0000-0000-000000000002");
    private static final UUID CANCELLED_ID = UUID.fromString("40000000-0000-0000-0000-000000000003");
    private static final UUID LONG_LOT = UUID.fromString("50000000-0000-0000-0000-000000000001");
    private static final UUID LONG_LOT_REVISION_2 = UUID.fromString("50000000-0000-0000-0000-000000000002");
    private static final UUID SHORT_LOT = UUID.fromString("50000000-0000-0000-0000-000000000003");
    private static final UUID SUPERSEDED_SHORT_LOT = UUID.fromString("50000000-0000-0000-0000-000000000004");
    private static final UUID LEGACY_LOT = UUID.fromString("50000000-0000-0000-0000-000000000005");

    private JdbcTemplate jdbc;
    private HistoricalPositionSourceRepository repository;
    private HistoricalPriceSourceRepository priceRepository;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("DROP TABLE IF EXISTS user_instrument_prices");
        jdbc.execute("DROP TABLE IF EXISTS investment_instruments");
        jdbc.execute("DROP TABLE IF EXISTS instrument_prices");
        jdbc.execute("DROP TABLE IF EXISTS listed_asset_corporate_action_portfolios");
        jdbc.execute("DROP TABLE IF EXISTS listed_asset_corporate_actions");
        jdbc.execute("DROP TABLE IF EXISTS bond_payment_event_portfolios");
        jdbc.execute("DROP TABLE IF EXISTS bond_payment_events");
        jdbc.execute("DROP TABLE IF EXISTS fund_income_event_lot_allocations");
        jdbc.execute("DROP TABLE IF EXISTS fund_income_event_portfolios");
        jdbc.execute("DROP TABLE IF EXISTS fund_income_events");
        jdbc.execute("DROP TABLE IF EXISTS investment_lot_allocations");
        jdbc.execute("DROP TABLE IF EXISTS investment_lots");
        jdbc.execute("DROP TABLE IF EXISTS investment_transactions");
        jdbc.execute("""
                CREATE TABLE investment_transactions (
                    id uuid PRIMARY KEY,
                    owner_id uuid NOT NULL,
                    portfolio_id uuid NOT NULL,
                    instrument_id uuid NOT NULL,
                    trade_date date NOT NULL,
                    side varchar(10) NOT NULL,
                    quantity numeric(24,8) NOT NULL,
                    net_amount numeric(24,8) NOT NULL,
                    currency varchar(3) NOT NULL,
                    revision integer NOT NULL,
                    created_at timestamptz NOT NULL,
                    status varchar(20) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE investment_lots (
                    id uuid PRIMARY KEY,
                    origin varchar(24) NOT NULL,
                    superseded_at timestamptz,
                    short_opening_transaction_id uuid,
                    original_cost_basis numeric(24,8) NOT NULL,
                    owner_id uuid, portfolio_id uuid, instrument_id uuid,
                    acquisition_date date, quantity_original numeric(24,8),
                    calculation_revision integer, baseline_lot_id uuid, created_at timestamptz
                )
                """);
        jdbc.execute("""
                CREATE TABLE investment_lot_allocations (
                    id uuid PRIMARY KEY,
                    investment_transaction_id uuid NOT NULL,
                    investment_lot_id uuid NOT NULL,
                    allocated_cost_basis numeric(24,8) NOT NULL,
                    calculation_revision integer NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE investment_instruments (
                    id uuid PRIMARY KEY, currency varchar(3) NOT NULL
                )
                """);
        jdbc.update("INSERT INTO investment_instruments VALUES (?, 'BRL')", INSTRUMENT);
        jdbc.execute("""
                CREATE TABLE fund_income_events (
                    id uuid PRIMARY KEY, owner_id uuid NOT NULL, instrument_id uuid NOT NULL,
                    currency varchar(3) NOT NULL, event_type varchar(24) NOT NULL,
                    payment_date date NOT NULL, created_at timestamptz NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE fund_income_event_portfolios (
                    id uuid PRIMARY KEY, event_id uuid NOT NULL, owner_id uuid NOT NULL,
                    portfolio_id uuid NOT NULL, interest_amount numeric(24,8) NOT NULL,
                    amortization_amount numeric(24,8) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE fund_income_event_lot_allocations (
                    id uuid PRIMARY KEY, event_portfolio_id uuid NOT NULL,
                    cost_basis_before numeric(24,8) NOT NULL, cost_basis_after numeric(24,8) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE bond_payment_events (
                    id uuid PRIMARY KEY, owner_id uuid NOT NULL, instrument_id uuid NOT NULL,
                    currency varchar(3) NOT NULL, event_type varchar(20) NOT NULL,
                    interest_reincorporated boolean NOT NULL, payment_date date NOT NULL,
                    created_at timestamptz NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE bond_payment_event_portfolios (
                    id uuid PRIMARY KEY, owner_id uuid NOT NULL, event_id uuid NOT NULL,
                    portfolio_id uuid NOT NULL, interest_amount numeric(24,8) NOT NULL,
                    principal_amortized_amount numeric(24,8) NOT NULL,
                    principal_redeemed_amount numeric(24,8) NOT NULL, realized_loss numeric(24,8) NOT NULL,
                    quantity_before numeric(24,8) NOT NULL, quantity_after numeric(24,8) NOT NULL,
                    cost_basis_before numeric(24,8) NOT NULL, cost_basis_after numeric(24,8) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE listed_asset_corporate_actions (
                    id uuid PRIMARY KEY, owner_id uuid NOT NULL, instrument_id uuid NOT NULL,
                    event_type varchar(40) NOT NULL, ex_date date NOT NULL, payment_date date,
                    currency varchar(3) NOT NULL, interest_amount_per_unit numeric(24,8),
                    created_at timestamptz NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE listed_asset_corporate_action_portfolios (
                    id uuid PRIMARY KEY, event_id uuid NOT NULL, owner_id uuid NOT NULL,
                    portfolio_id uuid NOT NULL, eligible_quantity numeric(24,8) NOT NULL,
                    gross_amount numeric(24,8) NOT NULL, tax_amount numeric(24,8) NOT NULL,
                    quantity_before numeric(24,8) NOT NULL, quantity_after numeric(24,8) NOT NULL,
                    cost_basis_before numeric(24,8) NOT NULL, cost_basis_after numeric(24,8) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE instrument_prices (
                    id uuid PRIMARY KEY, instrument_id uuid NOT NULL, effective_at timestamptz NOT NULL,
                    price numeric(24,8) NOT NULL, currency varchar(3) NOT NULL, source varchar(40) NOT NULL,
                    origin varchar(24) NOT NULL, price_type varchar(24) NOT NULL,
                    status varchar(16) NOT NULL, recorded_at timestamptz NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE user_instrument_prices (
                    id uuid PRIMARY KEY, user_id uuid NOT NULL, instrument_id uuid NOT NULL,
                    reference_date date NOT NULL, price numeric(24,8) NOT NULL, currency varchar(3) NOT NULL,
                    price_type varchar(24) NOT NULL, superseded_at timestamptz,
                    origin varchar(40) NOT NULL, recorded_at timestamptz NOT NULL
                )
                """);
        insertTransaction(BUY_ID, PORTFOLIO, LocalDate.of(2026, 1, 2), "BUY", "2", "180", 1,
                "2026-01-02T12:00:00Z", "CONFIRMED");
        insertTransaction(SELL_ID, PORTFOLIO, LocalDate.of(2026, 1, 3), "SELL", "4", "400", 2,
                "2026-01-03T12:00:00Z", "CONFIRMED");
        insertTransaction(CANCELLED_ID, PORTFOLIO, LocalDate.of(2026, 1, 4), "SELL", "1", "100", 1,
                "2026-01-04T12:00:00Z", "CANCELLED");
        insertTransaction(UUID.fromString("40000000-0000-0000-0000-000000000004"),
                OTHER_PORTFOLIO, LocalDate.of(2026, 1, 2), "BUY", "1", "50", 1,
                "2026-01-02T13:00:00Z", "CONFIRMED");

        jdbc.update("""
                INSERT INTO investment_lots
                    (id, origin, superseded_at, short_opening_transaction_id, original_cost_basis,
                     owner_id, portfolio_id, instrument_id)
                VALUES (?, 'PURCHASE', NULL, NULL, 100, ?, ?, ?)
                """, LONG_LOT, OWNER, PORTFOLIO, INSTRUMENT);
        jdbc.update("""
                INSERT INTO investment_lots
                    (id, origin, superseded_at, short_opening_transaction_id, original_cost_basis,
                     owner_id, portfolio_id, instrument_id)
                VALUES (?, 'PURCHASE', NULL, NULL, 45, ?, ?, ?)
                """, LONG_LOT_REVISION_2, OWNER, PORTFOLIO, INSTRUMENT);
        jdbc.update("""
                INSERT INTO investment_lots
                    (id, origin, superseded_at, short_opening_transaction_id, original_cost_basis,
                     owner_id, portfolio_id, instrument_id, calculation_revision)
                VALUES (?, 'SHORT_OPENING', NULL, ?, 20, ?, ?, ?, 2)
                """, SHORT_LOT, SELL_ID, OWNER, PORTFOLIO, INSTRUMENT);
        jdbc.update("""
                INSERT INTO investment_lots
                    (id, origin, superseded_at, short_opening_transaction_id, original_cost_basis,
                     owner_id, portfolio_id, instrument_id, calculation_revision)
                VALUES (?, 'SHORT_OPENING', '2026-01-05T00:00:00Z', ?, 100, ?, ?, ?, 1)
                """, SUPERSEDED_SHORT_LOT, SELL_ID, OWNER, PORTFOLIO, INSTRUMENT);

        insertAllocation(UUID.fromString("60000000-0000-0000-0000-000000000001"),
                BUY_ID, SHORT_LOT, "200", 1);
        insertAllocation(UUID.fromString("60000000-0000-0000-0000-000000000002"),
                SELL_ID, LONG_LOT, "40", 1);
        insertAllocation(UUID.fromString("60000000-0000-0000-0000-000000000003"),
                SELL_ID, LONG_LOT_REVISION_2, "45", 2);

        jdbc.update("""
                INSERT INTO investment_lots
                    (id, origin, superseded_at, short_opening_transaction_id, original_cost_basis,
                     owner_id, portfolio_id, instrument_id, acquisition_date, quantity_original,
                     calculation_revision, baseline_lot_id, created_at)
                VALUES (?, 'LEGACY_OPENING', NULL, NULL, 300, ?, ?, ?, '2025-12-31', 3, 1, NULL,
                    '2025-12-31T12:00:00Z')
                """, LEGACY_LOT, OWNER, PORTFOLIO, INSTRUMENT);

        UUID fundEvent = UUID.fromString("70000000-0000-0000-0000-000000000001");
        UUID fundPortfolioEvent = UUID.fromString("71000000-0000-0000-0000-000000000001");
        jdbc.update("""
                INSERT INTO fund_income_events VALUES (?, ?, ?, 'BRL', 'DISTRIBUTION', '2026-01-10', '2026-01-09T12:00:00Z')
                """, fundEvent, OWNER, INSTRUMENT);
        jdbc.update("""
                INSERT INTO fund_income_event_portfolios VALUES (?, ?, ?, ?, 10, 5)
                """, fundPortfolioEvent, fundEvent, OWNER, PORTFOLIO);
        jdbc.update("""
                INSERT INTO fund_income_event_lot_allocations VALUES (?, ?, 100, 95)
                """, UUID.fromString("72000000-0000-0000-0000-000000000001"), fundPortfolioEvent);

        UUID bondEvent = UUID.fromString("70000000-0000-0000-0000-000000000002");
        jdbc.update("""
                INSERT INTO bond_payment_events VALUES (?, ?, ?, 'BRL', 'COUPON', true, '2026-01-11', '2026-01-10T12:00:00Z')
                """, bondEvent, OWNER, INSTRUMENT);
        jdbc.update("""
                INSERT INTO bond_payment_event_portfolios VALUES (?, ?, ?, ?, 8, 0, 0, 0, 2, 2, 100, 108)
                """, UUID.fromString("71000000-0000-0000-0000-000000000002"),
                OWNER, bondEvent, PORTFOLIO);

        UUID splitEvent = UUID.fromString("70000000-0000-0000-0000-000000000003");
        UUID splitPortfolioEvent = UUID.fromString("71000000-0000-0000-0000-000000000003");
        jdbc.update("""
                INSERT INTO listed_asset_corporate_actions
                    VALUES (?, ?, ?, 'SPLIT', '2026-01-12', NULL, 'BRL', NULL, '2026-01-11T12:00:00Z')
                """, splitEvent, OWNER, INSTRUMENT);
        jdbc.update("""
                INSERT INTO listed_asset_corporate_action_portfolios
                    VALUES (?, ?, ?, ?, 2, 0, 0, 2, 4, 100, 100)
                """, splitPortfolioEvent, splitEvent, OWNER, PORTFOLIO);

        UUID dividendEvent = UUID.fromString("70000000-0000-0000-0000-000000000004");
        jdbc.update("""
                INSERT INTO listed_asset_corporate_actions
                    VALUES (?, ?, ?, 'DIVIDEND', '2026-01-12', '2026-01-14', 'BRL', NULL, '2026-01-11T13:00:00Z')
                """, dividendEvent, OWNER, INSTRUMENT);
        jdbc.update("""
                INSERT INTO listed_asset_corporate_action_portfolios
                    VALUES (?, ?, ?, ?, 2, 20, 2, 2, 2, 100, 100)
                """, UUID.fromString("71000000-0000-0000-0000-000000000004"),
                dividendEvent, OWNER, PORTFOLIO);

        jdbc.update("""
                INSERT INTO instrument_prices VALUES (?, ?, '2026-01-15T18:00:00Z', 100, 'BRL',
                    'market-data-provider', 'OFFICIAL_PROVIDER', 'CLOSE', 'ACTIVE', '2026-01-15T19:00:00Z')
                """, UUID.fromString("73000000-0000-0000-0000-000000000001"), INSTRUMENT);
        jdbc.update("""
                INSERT INTO user_instrument_prices VALUES (?, ?, ?, '2026-01-14', 90, 'BRL',
                    'MANUAL', NULL, 'MANUAL_ENTRY', '2026-01-14T19:00:00Z')
                """, UUID.fromString("73000000-0000-0000-0000-000000000002"), OWNER, INSTRUMENT);

        repository = new HistoricalPositionSourceRepository(jdbc);
        priceRepository = new HistoricalPriceSourceRepository(jdbc);
    }


    @Test
    void loadsOnlyOriginalLegacyOpeningLotsAsHistoricalStartingBalances() {
        List<HistoricalPositionMovement> movements =
                repository.loadLegacyOpeningMovements(OWNER, PORTFOLIO, LocalDate.of(2026, 1, 31));

        assertThat(movements).hasSize(1);
        HistoricalPositionMovement opening = movements.getFirst();
        assertThat(opening.id()).isEqualTo(LEGACY_LOT);
        assertThat(opening.effectiveDate()).isEqualTo(LocalDate.of(2025, 12, 31));
        assertThat(opening.quantityDelta()).isEqualByComparingTo("3");
        assertThat(opening.costBasisDelta()).isEqualByComparingTo("300");
    }

    @Test
    void loadsOnlyConfirmedOwnerPortfolioTradesAndLatestImmutableLotAllocationRevision() {
        List<HistoricalInvestmentTransaction> transactions =
                repository.loadConfirmedTransactions(OWNER, PORTFOLIO, LocalDate.of(2026, 1, 31));

        assertThat(transactions).hasSize(2);
        HistoricalInvestmentTransaction buy = transactions.get(0);
        HistoricalInvestmentTransaction sell = transactions.get(1);

        assertThat(buy.id()).isEqualTo(BUY_ID);
        assertThat(buy.side()).isEqualTo(HistoricalInvestmentTransaction.Side.BUY);
        assertThat(buy.shortProceeds()).isEqualByComparingTo(new BigDecimal("200"));
        assertThat(buy.longCostRemoved()).isEqualByComparingTo(BigDecimal.ZERO);

        assertThat(sell.id()).isEqualTo(SELL_ID);
        assertThat(sell.side()).isEqualTo(HistoricalInvestmentTransaction.Side.SELL);
        assertThat(sell.longCostRemoved()).isEqualByComparingTo(new BigDecimal("45"));
        assertThat(sell.shortProceeds()).isEqualByComparingTo(new BigDecimal("20"));
        assertThat(sell.sourceRecordedAt()).isAfter(buy.sourceRecordedAt());
    }


    @Test
    void loadsFundIncomeWithPaymentDateAndSeparatesInterestFromPrincipalAmortization() {
        List<HistoricalPositionMovement> movements =
                repository.loadFundIncomeMovements(OWNER, PORTFOLIO, LocalDate.of(2026, 1, 31));

        assertThat(movements).hasSize(1);
        HistoricalPositionMovement movement = movements.getFirst();
        assertThat(movement.effectiveDate()).isEqualTo(LocalDate.of(2026, 1, 10));
        assertThat(movement.interestIncome()).isEqualByComparingTo("10");
        assertThat(movement.principalReturned()).isEqualByComparingTo("5");
        assertThat(movement.costBasisDelta()).isEqualByComparingTo("-5");
    }

    @Test
    void loadsReinvestedBondCouponAsCostBasisWithoutInventingCashIncome() {
        List<HistoricalPositionMovement> movements =
                repository.loadBondPaymentMovements(OWNER, PORTFOLIO, LocalDate.of(2026, 1, 31));

        assertThat(movements).hasSize(1);
        HistoricalPositionMovement movement = movements.getFirst();
        assertThat(movement.effectiveDate()).isEqualTo(LocalDate.of(2026, 1, 11));
        assertThat(movement.interestIncome()).isEqualByComparingTo("0");
        assertThat(movement.costBasisDelta()).isEqualByComparingTo("8");
        assertThat(movement.quantityDelta()).isEqualByComparingTo("0");
    }

    @Test
    void splitsCorporateActionPositionEffectFromLaterDividendPayment() {
        List<HistoricalPositionMovement> movements =
                repository.loadListedAssetCorporateActionMovements(OWNER, PORTFOLIO, LocalDate.of(2026, 1, 31));

        assertThat(movements).hasSize(2);
        HistoricalPositionMovement split = movements.stream()
                .filter(value -> value.kind() == HistoricalPositionMovement.MovementKind.CORPORATE_ACTION)
                .findFirst().orElseThrow();
        HistoricalPositionMovement dividend = movements.stream()
                .filter(value -> value.kind() == HistoricalPositionMovement.MovementKind.CASH_DISTRIBUTION)
                .findFirst().orElseThrow();

        assertThat(split.effectiveDate()).isEqualTo(LocalDate.of(2026, 1, 12));
        assertThat(split.quantityDelta()).isEqualByComparingTo("2");
        assertThat(dividend.effectiveDate()).isEqualTo(LocalDate.of(2026, 1, 14));
        assertThat(dividend.otherCashDistribution()).isEqualByComparingTo("20");
    }


    @Test
    void loadsOwnerPortfolioScopedOfficialAndPersonalPriceHistoryByPolicy() {
        List<HistoricalPriceObservation> preferred = priceRepository.loadPriceObservations(
                OWNER, PORTFOLIO, LocalDate.of(2026, 1, 31),
                com.bracco.ledgerflow.portfolio.ValuationPriceSelection.Policy.PREFER_PERSONAL);
        List<HistoricalPriceObservation> personalOnly = priceRepository.loadPriceObservations(
                OWNER, PORTFOLIO, LocalDate.of(2026, 1, 31),
                com.bracco.ledgerflow.portfolio.ValuationPriceSelection.Policy.PERSONAL_ONLY);
        List<HistoricalPriceObservation> officialOnly = priceRepository.loadPriceObservations(
                OWNER, PORTFOLIO, LocalDate.of(2026, 1, 31),
                com.bracco.ledgerflow.portfolio.ValuationPriceSelection.Policy.OFFICIAL_ONLY);

        assertThat(preferred).hasSize(2);
        assertThat(preferred).extracting(HistoricalPriceObservation::sourceType)
                .containsExactlyInAnyOrder(HistoricalPriceObservation.SourceType.OFFICIAL,
                        HistoricalPriceObservation.SourceType.PERSONAL);
        assertThat(personalOnly).singleElement()
                .extracting(HistoricalPriceObservation::price)
                .isEqualTo(new BigDecimal("90.00000000"));
        assertThat(officialOnly).singleElement()
                .extracting(HistoricalPriceObservation::price)
                .isEqualTo(new BigDecimal("100.00000000"));
    }

    private void insertTransaction(UUID id, UUID portfolioId, LocalDate tradeDate, String side,
            String quantity, String netAmount, int revision, String createdAt, String status) {
        jdbc.update("""
                INSERT INTO investment_transactions
                    (id, owner_id, portfolio_id, instrument_id, trade_date, side, quantity,
                     net_amount, currency, revision, created_at, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'BRL', ?, ?::timestamptz, ?)
                """, id, OWNER, portfolioId, INSTRUMENT, tradeDate, side,
                new BigDecimal(quantity), new BigDecimal(netAmount), revision, createdAt, status);
    }

    private void insertAllocation(UUID id, UUID transactionId, UUID lotId,
            String allocatedCost, int calculationRevision) {
        jdbc.update("""
                INSERT INTO investment_lot_allocations
                    (id, investment_transaction_id, investment_lot_id, allocated_cost_basis, calculation_revision)
                VALUES (?, ?, ?, ?, ?)
                """, id, transactionId, lotId, new BigDecimal(allocatedCost), calculationRevision);
    }
}
