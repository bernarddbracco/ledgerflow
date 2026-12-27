package com.bracco.ledgerflow.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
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

        assertEquals(18, applicationTableCount());
        assertTrue(tableExists("instrument_price_audit_logs"));
        assertTrue(columnExists("instrument_prices", "status"));
        // An empty bootstrap has no legacy prices to backfill into the audit log.
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM instrument_price_audit_logs "
                        + "WHERE actor = 'SYSTEM_MIGRATION' AND action = 'CREATED'",
                Integer.class));
        assertEquals(6, jdbc.queryForObject(
                "SELECT COUNT(*) FROM databasechangelog", Integer.class));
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
                        + "VALUES (?, 'BRL', CURRENT_TIMESTAMP, 12.50, CURRENT_TIMESTAMP, 'B3', ?)",
                java.util.UUID.randomUUID(), instrumentId);
        runLiquibase();

        assertEquals(18, applicationTableCount());
        assertTrue(tableExists("instrument_price_audit_logs"));
        assertTrue(columnExists("instrument_prices", "status"));
        // Liquibase records all six changeSets, including preconditions that mark a changeSet as ran.
        assertEquals(6, jdbc.queryForObject(
                "SELECT COUNT(*) FROM databasechangelog", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM databasechangelog WHERE id = '20261227-001-existing-schema-baseline'",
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
