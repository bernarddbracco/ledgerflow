package com.bracco.ledgerflow.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class PortfolioSnapshotSchemaIntegrationTest {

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
    void shouldCreateVersionedPositionSnapshotSchema() throws Exception {
        runLiquibase();

        assertTrue(tableExists("portfolio_position_snapshots"));
        assertTrue(tableExists("portfolio_position_snapshot_versions"));
        assertTrue(tableExists("portfolio_snapshot_recalculation_runs"));

        assertTrue(columnExists("portfolio_position_snapshots", "purchase_amount"));
        assertTrue(columnExists("portfolio_position_snapshots", "sale_amount"));
        assertTrue(columnExists("portfolio_position_snapshots", "cash_distributions_received_amount"));
        assertTrue(columnExists("portfolio_position_snapshots", "quality_status"));
        assertTrue(columnExists("portfolio_position_snapshots", "current_version_id"));

        assertTrue(columnExists("portfolio_position_snapshot_versions", "source_data_reference"));
        assertTrue(columnExists("portfolio_position_snapshot_versions", "source_fingerprint"));
        assertTrue(columnExists("portfolio_position_snapshot_versions", "supersedes_version_id"));
        assertTrue(columnExists("portfolio_position_snapshot_versions", "price_reference_id"));
        assertTrue(columnExists("portfolio_position_snapshot_versions", "fx_reference_id"));

        assertTrue(columnExists("portfolio_snapshot_recalculation_runs", "source_watermark"));
        assertTrue(columnExists("portfolio_snapshot_recalculation_runs", "idempotency_key"));
        assertTrue(columnExists("portfolio_snapshot_recalculation_runs", "requested_by"));

        assertEquals("0", jdbc.queryForObject(
                "SELECT column_default FROM information_schema.columns "
                        + "WHERE table_schema = 'public' AND table_name = 'portfolio_position_snapshots' "
                        + "AND column_name = 'purchase_amount'",
                String.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_indexes "
                        + "WHERE schemaname = 'public' AND indexname = 'uk_portfolio_position_snapshot_original'",
                Integer.class));
    }

    @Test
    void shouldPreventTruncatingImmutablePositionSnapshotVersions() throws Exception {
        runLiquibase();

        assertThrows(DataAccessException.class,
                () -> jdbc.execute("TRUNCATE TABLE public.portfolio_position_snapshot_versions"));
    }

    private void runLiquibase() throws Exception {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog("classpath:db/changelog/db.changelog-master.yaml");
        liquibase.afterPropertiesSet();
    }

    private boolean tableExists(String tableName) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_name = ?)",
                Boolean.class, tableName));
    }

    private boolean columnExists(String tableName, String columnName) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM information_schema.columns "
                        + "WHERE table_schema = 'public' AND table_name = ? AND column_name = ?)",
                Boolean.class, tableName, columnName));
    }
}
