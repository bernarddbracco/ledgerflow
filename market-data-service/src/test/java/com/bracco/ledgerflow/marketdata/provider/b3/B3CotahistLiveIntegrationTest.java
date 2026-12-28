package com.bracco.ledgerflow.marketdata.provider.b3;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Downloads the official 2025 COTAHIST archive and persists a focused real-data sample. */
@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "app.imports.scheduling-enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@EnabledIfSystemProperty(named = "marketdata.live", matches = "true")
class B3CotahistLiveIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private B3CotahistMarketDataAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void downloadsOfficialCotahistAndPersistsPetrobrasAndValeQuotes() {
        var result = adapter.importYear(2025, Set.of("PETR4", "VALE3"), "github-actions-live-smoke");

        assertThat(result.recordsReceived()).isPositive();
        assertThat(result.recordsInserted() + result.recordsUpdated() + result.recordsSkipped()).isPositive();
        assertThat(jdbc.queryForObject(
                "select count(*) from market_prices where provider_code = 'B3_COTAHIST'", Long.class))
                .isPositive();
        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_import_runs where provider_code = 'B3_COTAHIST'", Long.class))
                .isEqualTo(1L);
    }
}
