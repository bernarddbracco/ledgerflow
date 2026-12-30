package com.bracco.ledgerflow.marketdata.provider.bls;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Calls the official unauthenticated BLS Public Data API and persists derived monthly CPI changes. */
@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "app.imports.scheduling-enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@EnabledIfSystemProperty(named = "marketdata.live", matches = "true")
class BlsCpiLiveIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private BlsCpiMarketDataAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void queriesOfficialBlsCpiSeriesAndPersistsMonthlyInflationObservations() {
        var result = adapter.importLatestTenYears("github-actions-live-smoke");

        assertThat(result.recordsReceived()).isGreaterThan(100);
        assertThat(result.recordsInserted() + result.recordsUpdated() + result.recordsSkipped()).isPositive();
        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_indicator_observations where provider_code = 'BLS_CPI'",
                Long.class)).isGreaterThan(100L);
        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_import_runs where provider_code = 'BLS_CPI'",
                Long.class)).isEqualTo(1L);
    }
}
