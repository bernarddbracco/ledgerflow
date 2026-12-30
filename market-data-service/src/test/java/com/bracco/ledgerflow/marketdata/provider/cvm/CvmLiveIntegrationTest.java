package com.bracco.ledgerflow.marketdata.provider.cvm;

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

/** Calls the live CVM dataset and verifies the latest NAV/PL observations are persisted. */
@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "app.imports.scheduling-enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@EnabledIfSystemProperty(named = "marketdata.live", matches = "true")
class CvmLiveIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private CvmMarketDataAdapter adapter;

    @Autowired
    private CvmFundCatalogImportService catalogue;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void downloadsOfficialCvmZipAndPersistsLatestDailyNavAndNetAssets() {
        catalogue.importComplete("github-actions-live-smoke");
        var result = adapter.importLatest("github-actions-live-smoke");

        assertThat(result.recordsReceived()).isPositive();
        assertThat(result.recordsInserted() + result.recordsUpdated() + result.recordsSkipped()).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from market_prices where provider_code = 'CVM'", Long.class))
                .isPositive();
        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_indicator_observations where provider_code = 'CVM'", Long.class))
                .isPositive();
        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_import_runs where provider_code = 'CVM'", Long.class))
                .isEqualTo(2L);
    }
}
