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
        assertTrue(tableExists("portfolio_snapshot_price_invalidations"));
        assertTrue(tableExists("portfolio_position_snapshot_staging"));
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
        assertEquals(EXPECTED_CHANGESET_IDS.size(), jdbc.queryForObject("SELECT COUNT(*) FROM databasechangelog", Integer.class));
        assertEquals(new java.util.HashSet<>(EXPECTED_CHANGESET_IDS),
                new java.util.HashSet<>(jdbc.queryForList("SELECT id FROM databasechangelog ORDER BY orderexecuted", String.class)));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_indexes WHERE indexname = 'uk_instrument_prices_one_active_per_day'",
                Integer.class));
    }


    private static final java.util.List<String> EXPECTED_CHANGESET_IDS = java.util.List.of(
            "20261227-000-schema-preflight",
            "20261227-001-existing-schema-baseline",
            "20261227-002-create-empty-schema",
            "20261227-003-price-audit-history",
            "20261227-004-audit-immutability-function",
            "20261227-005-audit-immutability-trigger",
            "20261227-006-investment-lot-accounting",
            "20261227-007-lot-allocation-immutability-function",
            "20261227-008-lot-allocation-immutability-trigger",
            "20261227-009-investment-lot-terms-audit",
            "20261227-010-investment-lot-terms-audit-immutability",
            "20261227-011-portfolio-daily-history",
            "20261227-012-investment-transaction-audit-immutability-function",
            "20261227-013-investment-transaction-audit-immutability-trigger",
            "20261227-014-cash-ledger-immutability-function",
            "20261227-015-cash-ledger-immutability-trigger",
            "20261227-016-one-active-price-per-instrument-day",
            "20261227-017-short-selling-lots",
            "20261227-018-transaction-reprocessing-revisions",
            "20261227-019-immutable-cash-ledger",
            "20261227-020-portfolio-aliases-user-prices",
            "20261227-021-instrument-identifiers",
            "20261227-022-typed-investment-assets",
            "20261227-023-cash-ledger-asset-account-links",
            "20261227-024-bcb-institution-catalog-accounts",
            "20261227-025-investment-settlement-accounts",
            "20261227-026-securities-lending-contracts",
            "20261227-027-default-other-institution",
            "20261227-028-default-account-institution-function",
            "20261227-029-default-account-institution-trigger",
            "20261227-030-expand-investment-asset-classes",
            "20261228-031-reference-indices",
            "20261228-032-fixed-income-lot-dates-coupons",
            "20261228-033-fixed-income-yield-and-coupon-schedule",
            "20261228-034-user-instrument-names",
            "20261228-035-immutable-instrument-code-function",
            "20261228-036-immutable-instrument-code-trigger",
            "20261228-037-bond-master-and-coupon-schedule",
            "20261228-038-portfolio-country-and-bond-business-day-convention",
            "20261228-039-reference-index-observation-origin",
            "20261228-040-market-data-economic-indicator-projection",
            "20261229-041-add-commodity-asset-class",
            "20261229-042-issuer-catalog",
            "20261229-043-instrument-issuer-link",
            "20261229-044-authorized-instrument-code-changes",
            "20261229-045-treasury-direct-quote-snapshots",
            "20261229-046-ntnb-principal-code-normalization",
            "20261230-001-active-investment-lot-transaction-uniqueness",
            "20261229-047-instrument-identifier-kinds",
            "20261230-048-fund-rules-and-service-providers",
            "20261230-049-cvm-fund-instrument-cnpj",
            "20261230-050-cvm-fund-rule-import",
            "20261230-051-unmatched-market-price-events",
            "20261230-052-cvm-official-registration-identifiers",
            "20261230-053-smart-import-jobs",
            "20261230-054-fund-tax-redemptions",
            "20261230-055-fund-tax-immutability-function",
            "20261230-056-fund-tax-immutability-triggers",
            "20261231-057-fund-tax-rate-brackets",
            "20261231-058-manual-transaction-tax-entries",
            "20261231-059-iof-calculation-and-tax-assessments",
            "20261231-060-fixed-income-tax-regime-granularity",
            "20261231-061-owner-capital-flow-events",
            "20261231-061a-capital-flow-immutability-function",
            "20261231-061b-capital-flow-immutability-triggers",
            "20261231-062-portfolio-transfer-operations",
            "20261231-063-fund-income-events",
            "20261231-064-fund-income-audit-function",
            "20261231-065-fund-income-audit-trigger",
            "20261231-066-listed-asset-corporate-actions",
            "20261231-067-listed-asset-corporate-action-immutability-function",
            "20261231-068-listed-asset-corporate-action-immutability-trigger",
            "20261231-069-bond-payment-events",
            "20261231-070-bond-payment-event-immutability-function",
            "20261231-071-bond-payment-event-portfolio-function",
            "20261231-072-bond-payment-event-immutability-trigger",
            "20261231-073-investor-tax-residency-and-international-bonds",
            "20261231-074-bond-payment-event-investor-tax-snapshot-immutability",
            "20261231-077-investor-effective-tax-settings",
            "20261231-078-fund-income-investor-tax-snapshot",
            "20261231-079-investor-tax-settings-immutability-function",
            "20261231-080-investor-tax-settings-immutability-trigger",
            "20261231-081-fund-domicile-and-tax-profile-snapshot",
            "20261231-075-fund-income-interest-percent-source",
            "20261231-076-listed-asset-corporate-action-interest-percent",
            "20261231-082-position-snapshot-versioning",
            "20261231-083-position-snapshot-version-immutability-function",
            "20261231-084-position-snapshot-version-immutability-trigger",
            "20261231-085-snapshot-price-invalidation",
            "20261231-086-position-snapshot-staging",
            "20261231-087-carried-forward-snapshot-quality");

    @Test
    void shouldReapplyLiquibaseWithoutChangingSchemaOrMigrationHistory() throws Exception {
        runLiquibase();
        String before = liquibaseHistoryFingerprint();
        int tablesBefore = applicationTableCount();
        int taxBracketsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM fund_tax_rate_brackets", Integer.class);
        runLiquibase();
        assertEquals(before, liquibaseHistoryFingerprint(), "Liquibase re-run changed migration history/checksums");
        assertEquals(tablesBefore, applicationTableCount());
        assertEquals(taxBracketsBefore, jdbc.queryForObject("SELECT COUNT(*) FROM fund_tax_rate_brackets", Integer.class));
        assertEquals(EXPECTED_CHANGESET_IDS.size(), jdbc.queryForObject("SELECT COUNT(*) FROM databasechangelog", Integer.class));
    }

    @Test
    void shouldInstallFiscalMigrations054Through060Completely() throws Exception {
        runLiquibase();
        assertTablesExist("fund_tax_rules", "fund_tax_events", "fund_tax_event_instruments",
                "investment_lot_tax_snapshots", "fund_tax_event_lots", "investment_lot_tax_adjustments",
                "fund_redemption_tax_previews", "fund_tax_audit_history", "fund_redemption_tax_preview_allocations",
                "fund_redemption_tax_executions", "fund_tax_rate_brackets", "investment_transaction_tax_entries");
        assertColumnsExist("fund_tax_rules", "iof_enabled");
        assertColumnsExist("fund_redemption_tax_previews", "estimated_iof");
        assertColumnsExist("fund_redemption_tax_preview_allocations", "estimated_iof");
        assertColumnsExist("investment_transaction_tax_entries", "manual_income_tax_amount", "manual_iof_amount",
                "calculated_income_tax_amount", "calculated_iof_amount", "calculation_details",
                "income_tax_regime", "version_number", "reason", "evidence_reference");
        assertConstraintsExist("ck_fund_tax_rule_dates", "ck_fund_tax_rule_rates", "ck_fund_tax_rule_months",
                "ck_fund_tax_rule_regime", "ck_fund_tax_rule_source", "ck_fund_tax_rule_review",
                "ck_fund_tax_event_type", "ck_lot_tax_snapshot_positive", "ck_lot_tax_snapshot_provenance",
                "ck_lot_tax_adjustment_type", "ck_fund_redemption_preview_strategy",
                "ck_fund_redemption_preview_quantity", "ck_fund_redemption_preview_allocation_quantity",
                "ck_fund_tax_bracket_regime", "ck_fund_tax_bracket_days", "ck_fund_tax_bracket_rate",
                "ck_fund_tax_bracket_dates", "ck_fund_tax_bracket_review", "uq_fund_tax_bracket_version",
                "ck_transaction_tax_nonnegative", "uk_transaction_tax_entry_version",
                "ck_transaction_tax_calculated_nonnegative", "ck_transaction_tax_regime");
        assertIndexesExist("ix_fund_tax_rules_effective", "ix_fund_tax_events_owner_date",
                "ix_lot_tax_snapshots_owner_portfolio_date", "ix_lot_tax_snapshots_lot_date",
                "ix_lot_tax_adjustments_owner_lot", "ix_fund_redemption_previews_owner_date",
                "ix_fund_tax_audit_owner_created", "ix_fund_redemption_tax_executions_owner",
                "ix_fund_tax_brackets_lookup", "idx_transaction_tax_entries_owner_transaction");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM pg_proc WHERE proname = 'prevent_fund_tax_record_mutation'", Integer.class));
        assertTriggersExist("trg_fund_tax_rules_immutable", "trg_fund_tax_events_immutable",
                "trg_fund_tax_event_instruments_immutable", "trg_fund_tax_event_lots_immutable",
                "trg_fund_tax_snapshots_immutable", "trg_fund_tax_adjustments_immutable",
                "trg_fund_tax_previews_immutable", "trg_fund_tax_preview_allocations_immutable",
                "trg_fund_tax_executions_immutable", "trg_fund_tax_audit_immutable",
                "trg_transaction_tax_entries_immutable");
        java.util.UUID taxOwnerId = java.util.UUID.randomUUID();
        jdbc.update("INSERT INTO app_users (id, created_at, name) VALUES (?, CURRENT_TIMESTAMP, 'Tax trigger test owner')",
                taxOwnerId);
        java.util.UUID taxEventId = java.util.UUID.randomUUID();
        jdbc.update("INSERT INTO fund_tax_events (id, owner_id, event_date, description, justification) "
                        + "VALUES (?, ?, DATE '2026-12-31', 'Trigger test', 'Verify append-only behavior')",
                taxEventId, taxOwnerId);
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE fund_tax_events SET description = 'mutated' WHERE id = ?", taxEventId));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "DELETE FROM fund_tax_events WHERE id = ?", taxEventId));
        assertEquals(6, jdbc.queryForObject("SELECT COUNT(*) FROM fund_tax_rate_brackets", Integer.class));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM fund_tax_rate_brackets WHERE tax_regime = 'SHORT_TERM'", Integer.class));
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM fund_tax_rate_brackets WHERE tax_regime = 'LONG_TERM'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM fund_tax_rate_brackets WHERE tax_regime = 'LONG_TERM' AND min_holding_days = 721 AND max_holding_days IS NULL AND income_tax_rate = 0.15", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint WHERE conname = 'ck_transaction_tax_regime' "
                        + "AND pg_get_constraintdef(oid) LIKE '%INCOME_TAX_EXEMPT%'",
                Integer.class));
    }

    private void assertTablesExist(String... names) {
        for (String name : names) assertTrue(tableExists(name), "Missing table: " + name);
    }
    private void assertColumnsExist(String table, String... names) {
        for (String name : names) assertTrue(columnExists(table, name), "Missing column: " + table + "." + name);
    }
    private void assertConstraintsExist(String... names) {
        for (String name : names) assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM pg_constraint WHERE conname = ?", Integer.class, name), "Missing constraint: " + name);
    }
    private void assertIndexesExist(String... names) {
        for (String name : names) assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM pg_indexes WHERE schemaname = 'public' AND indexname = ?", Integer.class, name), "Missing index: " + name);
    }
    private void assertTriggersExist(String... names) {
        for (String name : names) assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM pg_trigger WHERE tgname = ? AND NOT tgisinternal", Integer.class, name), "Missing trigger: " + name);
    }
    private String liquibaseHistoryFingerprint() {
        return jdbc.queryForObject("SELECT md5(string_agg(id || ':' || author || ':' || filename || ':' || md5sum || ':' || exectype, '|' ORDER BY orderexecuted)) FROM databasechangelog", String.class);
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
        assertEquals(EXPECTED_CHANGESET_IDS.size(), jdbc.queryForObject("SELECT COUNT(*) FROM databasechangelog", Integer.class));
        assertEquals(new java.util.HashSet<>(EXPECTED_CHANGESET_IDS),
                new java.util.HashSet<>(jdbc.queryForList("SELECT id FROM databasechangelog ORDER BY orderexecuted", String.class)));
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
