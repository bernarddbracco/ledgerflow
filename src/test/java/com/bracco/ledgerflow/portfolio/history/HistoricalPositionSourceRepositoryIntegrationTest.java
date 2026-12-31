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

    private JdbcTemplate jdbc;
    private HistoricalPositionSourceRepository repository;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        jdbc = new JdbcTemplate(dataSource);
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
                    original_cost_basis numeric(24,8) NOT NULL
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
        insertTransaction(BUY_ID, PORTFOLIO, LocalDate.of(2026, 1, 2), "BUY", "2", "180", 1,
                "2026-01-02T12:00:00Z", "CONFIRMED");
        insertTransaction(SELL_ID, PORTFOLIO, LocalDate.of(2026, 1, 3), "SELL", "4", "400", 2,
                "2026-01-03T12:00:00Z", "CONFIRMED");
        insertTransaction(CANCELLED_ID, PORTFOLIO, LocalDate.of(2026, 1, 4), "SELL", "1", "100", 1,
                "2026-01-04T12:00:00Z", "CANCELLED");
        insertTransaction(UUID.fromString("40000000-0000-0000-0000-000000000004"),
                OTHER_PORTFOLIO, LocalDate.of(2026, 1, 2), "BUY", "1", "50", 1,
                "2026-01-02T13:00:00Z", "CONFIRMED");

        jdbc.update("INSERT INTO investment_lots VALUES (?, 'PURCHASE', NULL, NULL, 100)",
                LONG_LOT);
        jdbc.update("INSERT INTO investment_lots VALUES (?, 'PURCHASE', NULL, NULL, 45)",
                LONG_LOT_REVISION_2);
        jdbc.update("INSERT INTO investment_lots VALUES (?, 'SHORT_OPENING', NULL, ?, 20)",
                SHORT_LOT, SELL_ID);
        jdbc.update("INSERT INTO investment_lots VALUES (?, 'SHORT_OPENING', '2026-01-05T00:00:00Z', ?, 100)",
                SUPERSEDED_SHORT_LOT, SELL_ID);

        insertAllocation(UUID.fromString("60000000-0000-0000-0000-000000000001"),
                BUY_ID, SHORT_LOT, "200", 1);
        insertAllocation(UUID.fromString("60000000-0000-0000-0000-000000000002"),
                SELL_ID, LONG_LOT, "40", 1);
        insertAllocation(UUID.fromString("60000000-0000-0000-0000-000000000003"),
                SELL_ID, LONG_LOT_REVISION_2, "45", 2);

        repository = new HistoricalPositionSourceRepository(jdbc);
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
