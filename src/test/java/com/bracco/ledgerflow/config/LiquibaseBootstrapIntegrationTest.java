package com.bracco.ledgerflow.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class LiquibaseBootstrapIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void resetDatabase() {
        dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("DROP SCHEMA public CASCADE");
        jdbc.execute("CREATE SCHEMA public");
    }

    @Test
    void shouldCreateCompleteSchemaFromEmptyDatabase() throws Exception {
        runLiquibase();
        assertTrue(applicationTableCount() >= 29);
        assertTrue(tableExists("portfolio_instrument_aliases"));
        assertTrue(tableExists("user_instrument_names"));
        assertTrue(tableExists("user_instrument_prices"));
        assertTrue(tableExists("instrument_identifiers"));
        assertTrue(tableExists("instrument_price_audit_logs"));
        assertTrue(tableExists("investment_lots"));
        assertTrue(tableExists("investment_lot_allocations"));
        assertTrue(tableExists("investment_lot_terms_audit_logs"));
        assertTrue(tableExists("investment_transaction_audit_logs"));
        assertTrue(tableExists("portfolio_cash_ledger_entries"));
        assertTrue(tableExists("smart_import_jobs"));
        assertTrue(tableExists("portfolio_position_snapshots"));
        assertTrue(tableExists("portfolio_cash_snapshots"));
        assertTrue(tableExists("reference_indices"));
        assertTrue(tableExists("reference_index_observations"));
        assertTrue(tableExists("investment_lot_coupon_schedule"));
        assertTrue(columnExists("investment_lots", "pre_fixed_rate_percent"));
        assertTrue(columnExists("investment_lots", "yield_day_basis"));
        assertTrue(columnExists("investment_lots", "yield_rate_convention"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM reference_indices WHERE code = 'CDI' AND rate_basis = 'ANNUALIZED_RATE'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM reference_indices WHERE code = 'IPCA' AND reference_previous_month = TRUE", Integer.class));
        assertTrue(columnExists("portfolio_cash_ledger_entries", "actor"));
        assertTrue(columnExists("portfolio_cash_ledger_entries", "reason"));
        assertTrue(tableExists("investment_transaction_reprocessing_runs"));
        assertTrue(columnExists("investment_lots", "contracted_rate_unit"));
        assertTrue(columnExists("investment_lots", "short_opening_transaction_id"));
        assertTrue(columnExists("investment_lots", "superseded_at"));
        assertTrue(columnExists("investment_lots", "calculation_revision"));
        assertTrue(columnExists("investment_transactions", "revision"));
        assertTrue(columnExists("investment_transactions", "projected_calculation_revision"));
        assertTrue(columnExists("portfolio_positions", "calculation_version"));
        assertTrue(columnExists("instrument_prices", "status"));
        assertTrue(columnExists("portfolios", "default_lot_allocation_method"));
        assertTrue(columnExists("investment_transactions", "allocation_method"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM investment_lots", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM investment_transaction_audit_logs", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM portfolio_cash_ledger_entries", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM instrument_price_audit_logs "
                + "WHERE actor = 'SYSTEM_MIGRATION' AND action = 'CREATED'", Integer.class));
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM databasechangelog", Integer.class) >= 22);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_indexes WHERE indexname = 'uk_instrument_prices_one_active_per_day'",
                Integer.class));
    }

    @Test
    void shouldAllowOptionsAndFuturesAssetClassesAndEquityReclassification() throws Exception {
        runLiquibase();

        java.util.UUID equityId = java.util.UUID.randomUUID();
        jdbc.update(
                "INSERT INTO investment_instruments "
                        + "(id, asset_class, code, created_at, currency, name, normalized_code, status, updated_at) "
                        + "VALUES (?, 'EQUITY', 'TEST-OPTIONS', CURRENT_TIMESTAMP, 'BRL', 'Test equity', "
                        + "'test-options', 'ACTIVE', CURRENT_TIMESTAMP)",
                equityId);

        // This is the production operation that previously failed when changing a stock into an option.
        jdbc.update("UPDATE investment_instruments SET asset_class = 'OPTIONS' WHERE id = ?", equityId);
        assertEquals("OPTIONS", jdbc.queryForObject(
                "SELECT asset_class FROM investment_instruments WHERE id = ?",
                String.class, equityId));

        java.util.UUID futuresId = java.util.UUID.randomUUID();
        jdbc.update(
                "INSERT INTO investment_instruments "
                        + "(id, asset_class, code, created_at, currency, name, normalized_code, status, "
                        + "updated_at, futures_point_value) "
                        + "VALUES (?, 'FUTURES', 'TEST-FUTURES', CURRENT_TIMESTAMP, 'BRL', 'Test future', "
                        + "'test-futures', 'ACTIVE', CURRENT_TIMESTAMP, 1.00000000)",
                futuresId);
        assertEquals("FUTURES", jdbc.queryForObject(
                "SELECT asset_class FROM investment_instruments WHERE id = ?",
                String.class, futuresId));
    }

    @Test
    void shouldAdoptExistingSchemaAndApplyOnlyNewMigrations() throws Exception {
        new ResourceDatabasePopulator(
                new ClassPathResource("db/changelog/sql/0001-baseline-schema.sql"))
                .execute(dataSource);

        assertEquals(17, applicationTableCount());
        java.util.UUID instrumentId = java.util.UUID.randomUUID();
        jdbc.update(
                "INSERT INTO investment_instruments "
                        + "(id, asset_class, code, created_at, currency, name, normalized_code, status, updated_at) "
                        + "VALUES (?, 'EQUITY', 'TEST3', CURRENT_TIMESTAMP, 'BRL', 'Test instrument', "
                        + "'TEST3', 'ACTIVE', CURRENT_TIMESTAMP)",
                instrumentId);
        jdbc.update(
                "INSERT INTO instrument_prices "
                        + "(id, currency, effective_at, price, recorded_at, \"source\", instrument_id) "
                        + "VALUES (?, 'BRL', TIMESTAMPTZ '2026-12-27 12:00:00-03', 12.50, CURRENT_TIMESTAMP, 'B3', ?)",
                java.util.UUID.randomUUID(), instrumentId);
        java.util.UUID duplicatePriceId = java.util.UUID.randomUUID();
        jdbc.update(
                "INSERT INTO instrument_prices "
                        + "(id, currency, effective_at, price, recorded_at, \"source\", instrument_id) "
                        + "VALUES (?, 'BRL', TIMESTAMPTZ '2026-12-27 14:00:00-03', 12.75, "
                        + "CURRENT_TIMESTAMP + INTERVAL '2 seconds', 'MANUAL', ?)",
                duplicatePriceId, instrumentId);

        java.util.UUID ownerId = java.util.UUID.randomUUID();
        java.util.UUID portfolioId = java.util.UUID.randomUUID();
        jdbc.update(
                "INSERT INTO app_users (id, created_at, name) VALUES (?, CURRENT_TIMESTAMP, 'Legacy owner')",
                ownerId);
        jdbc.update(
                "INSERT INTO portfolios (id, base_currency, created_at, name, normalized_name, status, updated_at, owner_id) "
                        + "VALUES (?, 'BRL', CURRENT_TIMESTAMP, 'Legacy portfolio', 'legacy portfolio', 'ACTIVE', CURRENT_TIMESTAMP, ?)",
                portfolioId, ownerId);
        jdbc.update(
                "INSERT INTO portfolio_positions (id, average_cost, cost_basis, created_at, currency, "
                        + "last_event_at, last_event_id, quantity, realized_pnl, updated_at, instrument_id, portfolio_id) "
                        + "VALUES (?, 10.00000000, 30.00000000, CURRENT_TIMESTAMP, 'BRL', CURRENT_TIMESTAMP, ?, "
                        + "3.00000000, 0, CURRENT_TIMESTAMP, ?, ?)",
                java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), instrumentId, portfolioId);

        java.util.UUID buyTransactionId = java.util.UUID.randomUUID();
        java.util.UUID sellTransactionId = java.util.UUID.randomUUID();
        jdbc.update(
                "INSERT INTO investment_transactions "
                        + "(id, created_at, currency, fees, gross_amount, idempotency_key, net_amount, quantity, "
                        + "request_fingerprint, settlement_date, side, status, trade_date, unit_price, "
                        + "instrument_id, owner_id, portfolio_id) "
                        + "VALUES (?, CURRENT_TIMESTAMP, 'BRL', 1, 20, 'legacy-buy-key', 21, 2, "
                        + "'legacy-buy-fingerprint', DATE '2026-12-20', 'BUY', 'CONFIRMED', "
                        + "DATE '2026-12-19', 10, ?, ?, ?) ",
                buyTransactionId, instrumentId, ownerId, portfolioId);
        jdbc.update(
                "INSERT INTO investment_transactions "
                        + "(id, created_at, currency, fees, gross_amount, idempotency_key, net_amount, quantity, "
                        + "request_fingerprint, settlement_date, side, status, trade_date, unit_price, "
                        + "instrument_id, owner_id, portfolio_id) "
                        + "VALUES (?, CURRENT_TIMESTAMP, 'BRL', 1, 12, 'legacy-sell-key', 11, 1, "
                        + "'legacy-sell-fingerprint', DATE '2026-12-21', 'SELL', 'CONFIRMED', "
                        + "DATE '2026-12-20', 12, ?, ?, ?) ",
                sellTransactionId, instrumentId, ownerId, portfolioId);

        runLiquibase();
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM instrument_prices WHERE instrument_id = ? AND status = 'ACTIVE'",
                Integer.class, instrumentId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM instrument_prices WHERE instrument_id = ? AND status = 'SUPERSEDED' "
                        + "AND superseded_by_price_id = ?",
                Integer.class, instrumentId, duplicatePriceId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM instrument_price_audit_logs WHERE instrument_price_id = ? "
                        + "AND action = 'CORRECTED' AND actor = 'SYSTEM_MIGRATION'",
                Integer.class, jdbc.queryForObject(
                        "SELECT id FROM instrument_prices WHERE instrument_id = ? AND status = 'SUPERSEDED'",
                        java.util.UUID.class, instrumentId)));


        assertTrue(applicationTableCount() >= 29);
        assertTrue(tableExists("instrument_price_audit_logs"));
        assertTrue(tableExists("investment_lots"));
        assertTrue(tableExists("investment_lot_allocations"));
        assertTrue(tableExists("investment_lot_terms_audit_logs"));
        assertTrue(tableExists("investment_transaction_audit_logs"));
        assertTrue(tableExists("portfolio_cash_ledger_entries"));
        assertTrue(tableExists("portfolio_position_snapshots"));
        assertTrue(tableExists("portfolio_cash_snapshots"));
        assertTrue(columnExists("investment_lots", "contracted_rate_unit"));
        assertTrue(columnExists("instrument_prices", "status"));
        assertTrue(columnExists("portfolios", "default_lot_allocation_method"));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM investment_lots WHERE origin = 'LEGACY_OPENING' "
                        + "AND portfolio_id = ? AND quantity_remaining = 3.00000000 "
                        + "AND remaining_cost_basis = 30.00000000 AND acquisition_unit_price IS NULL",
                Integer.class, portfolioId));
        java.util.UUID shortLotId = java.util.UUID.randomUUID();
        jdbc.update(
                "INSERT INTO investment_lots (id, owner_id, portfolio_id, instrument_id, "
                        + "short_opening_transaction_id, origin, acquisition_date, quantity_original, "
                        + "quantity_remaining, original_cost_basis, remaining_cost_basis, acquisition_unit_price) "
                        + "VALUES (?, ?, ?, ?, ?, 'SHORT_OPENING', DATE '2026-12-21', 1, 1, 11, 11, 11)",
                shortLotId, ownerId, portfolioId, instrumentId, sellTransactionId);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM investment_lots WHERE id = ? AND origin = 'SHORT_OPENING'",
                Integer.class, shortLotId));
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(*) FROM investment_transaction_audit_logs WHERE actor = 'SYSTEM_MIGRATION' "
                        + "AND action = 'CREATED' AND revision = 1", Integer.class));
        java.util.UUID buyAuditId = jdbc.queryForObject(
                "SELECT id FROM investment_transaction_audit_logs WHERE investment_transaction_id = ?",
                java.util.UUID.class, buyTransactionId);
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE investment_transaction_audit_logs SET reason = 'tampered' WHERE id = ?",
                buyAuditId));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "DELETE FROM investment_transaction_audit_logs WHERE id = ?",
                buyAuditId));
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(*) FROM portfolio_cash_ledger_entries WHERE portfolio_id = ? "
                        + "AND currency = 'BRL'", Integer.class, portfolioId));
        assertEquals(-21, jdbc.queryForObject(
                "SELECT signed_amount FROM portfolio_cash_ledger_entries WHERE source_transaction_id = ?",
                java.math.BigDecimal.class, buyTransactionId).intValueExact());
        assertEquals(11, jdbc.queryForObject(
                "SELECT signed_amount FROM portfolio_cash_ledger_entries WHERE source_transaction_id = ?",
                java.math.BigDecimal.class, sellTransactionId).intValueExact());

        // Short positions are represented by a negative quantity in daily snapshots.
        jdbc.update(
                "INSERT INTO portfolio_position_snapshots "
                        + "(id, portfolio_id, instrument_id, reference_date, quantity, average_cost, "
                        + "cost_basis, currency, calculated_at) "
                        + "VALUES (?, ?, ?, DATE '2026-12-22', -1, 10, 10, 'BRL', CURRENT_TIMESTAMP)",
                java.util.UUID.randomUUID(), portfolioId, instrumentId);
        assertEquals(-1, jdbc.queryForObject(
                "SELECT quantity FROM portfolio_position_snapshots WHERE portfolio_id = ? "
                        + "AND instrument_id = ? AND reference_date = DATE '2026-12-22'",
                java.math.BigDecimal.class, portfolioId, instrumentId).intValueExact());

        java.util.UUID originalBuyEntryId = jdbc.queryForObject(
                "SELECT id FROM portfolio_cash_ledger_entries WHERE source_transaction_id = ?",
                java.util.UUID.class, buyTransactionId);
        java.util.UUID correctionGroupId = java.util.UUID.randomUUID();
        jdbc.update(
                "INSERT INTO portfolio_cash_ledger_entries "
                        + "(id, owner_id, portfolio_id, currency, entry_type, effective_date, signed_amount, "
                        + "description, reverses_entry_id, correction_group_id, actor, reason) "
                        + "VALUES (?, ?, ?, 'BRL', 'REVERSAL', DATE '2026-12-22', 21, "
                        + "'Reverse original buy cash impact', ?, ?, ?, ?)",
                java.util.UUID.randomUUID(), ownerId, portfolioId, originalBuyEntryId, correctionGroupId,
                ownerId.toString(), "Test correction reversal");
        jdbc.update(
                "INSERT INTO portfolio_cash_ledger_entries "
                        + "(id, owner_id, portfolio_id, currency, entry_type, effective_date, signed_amount, "
                        + "description, source_transaction_id, correction_group_id, actor, reason) "
                        + "VALUES (?, ?, ?, 'BRL', 'INVESTMENT_BUY', DATE '2026-12-20', -25, "
                        + "'Corrected buy cash impact', ?, ?, ?, ?)",
                java.util.UUID.randomUUID(), ownerId, portfolioId, buyTransactionId, correctionGroupId,
                ownerId.toString(), "Test corrected cash impact");
        assertEquals(4, jdbc.queryForObject(
                "SELECT COUNT(*) FROM portfolio_cash_ledger_entries WHERE portfolio_id = ?",
                Integer.class, portfolioId));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE portfolio_cash_ledger_entries SET signed_amount = -99 WHERE id = ?",
                originalBuyEntryId));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "DELETE FROM portfolio_cash_ledger_entries WHERE id = ?",
                originalBuyEntryId));
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM databasechangelog", Integer.class) >= 22);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM databasechangelog WHERE id = '20261227-001-existing-schema-baseline'",
                Integer.class));
        java.util.UUID lotId = jdbc.queryForObject(
                "SELECT id FROM investment_lots WHERE portfolio_id = ? AND origin = 'LEGACY_OPENING' ORDER BY created_at, id LIMIT 1",
                java.util.UUID.class, portfolioId);
        jdbc.update(
                "INSERT INTO investment_lot_terms_audit_logs "
                        + "(investment_lot_id, changed_by_user_id, previous_terms, new_terms) "
                        + "VALUES (?, ?, '{}'::jsonb, jsonb_build_object('indexer', 'CDI'))",
                lotId, ownerId);
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE investment_lot_terms_audit_logs SET new_terms = '{}'::jsonb WHERE investment_lot_id = ?",
                lotId));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "DELETE FROM investment_lot_terms_audit_logs WHERE investment_lot_id = ?",
                lotId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_trigger WHERE tgname = 'trg_investment_transaction_audit_append_only'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_trigger WHERE tgname = 'trg_portfolio_cash_ledger_append_only'",
                Integer.class));
    }

    private void runLiquibase() throws Exception {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog("classpath:db/changelog/db.changelog-master.yaml");
        liquibase.afterPropertiesSet();
    }

    private int applicationTableCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_type = 'BASE TABLE' "
                        + "AND table_name NOT IN ('databasechangelog', 'databasechangeloglock')",
                Integer.class);
    }

    private boolean tableExists(String table) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_name = ?)",
                Boolean.class, table));
    }

    private boolean columnExists(String table, String column) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM information_schema.columns "
                        + "WHERE table_schema = 'public' AND table_name = ? AND column_name = ?)",
                Boolean.class, table, column));
    }
}
