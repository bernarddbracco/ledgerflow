package com.bracco.ledgerflow.marketdata.provider.tesouro;

import static org.assertj.core.api.Assertions.assertThat;

import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunRepository;
import com.bracco.ledgerflow.marketdata.domain.MarketPriceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Opt-in live-provider smoke test. It calls Tesouro Transparente over HTTPS
 * and persists the response into a real PostgreSQL Testcontainer.
 */
@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "app.imports.scheduling-enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@EnabledIfSystemProperty(named = "marketdata.live", matches = "true")
class TreasuryDirectLiveIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private TreasuryDirectMarketDataAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void downloadsOfficialCsvAndPersistsLatestQuotesIntoPostgres() {
        var result = adapter.importLatest("github-actions-live-smoke");

        assertThat(result.recordsReceived()).isPositive();
        assertThat(result.recordsInserted() + result.recordsUpdated() + result.recordsSkipped())
                .isPositive();
        assertThat(jdbc.queryForObject("select count(*) from market_prices", Long.class)).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from market_data_import_runs", Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select status from market_data_import_runs where id = ?",
                String.class, result.runId()))
                .isIn("SUCCEEDED", "PARTIAL");
    }
}
