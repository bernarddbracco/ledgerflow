package com.bracco.ledgerflow.marketdata;

import static org.assertj.core.api.Assertions.assertThat;

import com.bracco.ledgerflow.marketdata.domain.MarketDataCatalogService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataImportRunService;
import com.bracco.ledgerflow.marketdata.domain.MarketDataIndicatorImportService;
import com.bracco.ledgerflow.marketdata.domain.MarketPriceImportService;
import com.bracco.ledgerflow.marketdata.outbox.MarketDataOutboxService;
import java.util.Map;
import java.util.UUID;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class MarketDataPersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MarketDataOutboxService outbox;

    @Autowired
    private MarketDataCatalogService catalog;

    @Autowired
    private MarketPriceImportService priceImports;

    @Autowired
    private MarketDataImportRunService importRuns;

    @Autowired
    private MarketDataIndicatorImportService indicatorImports;

    @BeforeEach
    void clearMarketData() {
        jdbc.update("delete from market_data_outbox_events");
        jdbc.update("delete from market_data_indicator_observations");
        jdbc.update("delete from market_data_indicator_provider_series");
        jdbc.update("delete from market_data_indicators");
        jdbc.update("delete from market_prices");
        jdbc.update("delete from market_data_instrument_identifiers");
        jdbc.update("delete from market_data_import_runs");
        jdbc.update("delete from market_data_instruments");
    }

    @Test
    void liquibaseCreatesIndependentMarketDataSchemaAndSeedsProviders() {
        assertThat(count("market_data_providers")).isEqualTo(6);
        assertThat(count("market_data_instruments")).isZero();
        assertThat(count("market_prices")).isZero();
        assertThat(count("market_data_indicators")).isZero();
        assertThat(count("market_data_indicator_observations")).isZero();
        assertThat(count("market_data_import_runs")).isZero();
        assertThat(count("market_data_outbox_events")).isZero();
        assertThat(jdbc.queryForObject(
                "select enabled from market_data_providers where code = 'CVM'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "select enabled from market_data_providers where code = 'TESOURO_DIRETO'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "select enabled from market_data_providers where code = 'BCB_SGS'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "select enabled from market_data_providers where code = 'BLS_CPI'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "select enabled from market_data_providers where code = 'ANBIMA'", Boolean.class)).isFalse();
    }

    @Test
    void persistsVersionedOutboxEventInsideMarketDataDatabase() {
        UUID eventId = outbox.record(
                "market.price.updated",
                "MarketDataInstrument",
                "BR:ISIN:BRTEST000001",
                Map.of("canonicalKey", "BR:ISIN:BRTEST000001",
                        "price", "102.4500000000",
                        "currency", "BRL",
                        "effectiveAt", "2026-12-28T20:00:00Z"));

        var row = jdbc.queryForMap(
                "select event_type, schema_version, aggregate_id, payload "
                        + "from market_data_outbox_events where id = ?",
                eventId);

        assertThat(row.get("event_type")).isEqualTo("market.price.updated");
        assertThat(row.get("schema_version")).isEqualTo(1);
        assertThat(row.get("aggregate_id")).isEqualTo("BR:ISIN:BRTEST000001");
        assertThat(row.get("payload").toString()).contains(
                eventId.toString(), "market.price.updated", "canonicalKey", "102.4500000000");
    }


    @Test
    void resolvesCanonicalInstrumentAndImportsPricesIdempotentlyWithCorrectionEvents() {
        var instrument = catalog.resolveInstrument(
                "BR:TEST:PETR4", "EQUITY", "Petrobras PN", "BRL", null,
                "CVM", "TEST_CODE", "PETR4", null, null);
        assertThat(catalog.resolveInstrument(
                "BR:TEST:PETR4", "EQUITY", "Petrobras PN", "BRL", null,
                "CVM", "TEST_CODE", "PETR4", null, null).getId()).isEqualTo(instrument.getId());

        Instant effectiveAt = Instant.parse("2026-12-28T00:00:00Z");
        Instant observedAt = Instant.parse("2026-12-28T18:00:00Z");
        assertThat(priceImports.importPrice(instrument.getId(), "CVM", "CVM:PETR4:2026-12-28",
                "PETR4|2026-12-28", new BigDecimal("40.0000000000"), "BRL", "CLOSE",
                "Official closing price", effectiveAt, observedAt))
                .isEqualTo(MarketPriceImportService.ImportOutcome.CREATED);

        assertThat(priceImports.importPrice(instrument.getId(), "CVM", "CVM:PETR4:2026-12-28",
                "PETR4|2026-12-28", new BigDecimal("40.0000000000"), "BRL", "CLOSE",
                "Official closing price", effectiveAt, observedAt.plusSeconds(60)))
                .isEqualTo(MarketPriceImportService.ImportOutcome.UNCHANGED);

        assertThat(priceImports.importPrice(instrument.getId(), "CVM", "CVM:PETR4:2026-12-28",
                "PETR4|2026-12-28", new BigDecimal("41.0000000000"), "BRL", "CLOSE",
                "Official corrected closing price", effectiveAt, observedAt.plusSeconds(120)))
                .isEqualTo(MarketPriceImportService.ImportOutcome.UPDATED);

        assertThat(count("market_data_instruments")).isEqualTo(1);
        assertThat(count("market_data_instrument_identifiers")).isEqualTo(1);
        assertThat(count("market_prices")).isEqualTo(1);
        assertThat(count("market_data_outbox_events")).isEqualTo(2);
        assertThat(jdbc.queryForObject("select price from market_prices", BigDecimal.class))
                .isEqualByComparingTo("41.0000000000");
    }

    @Test
    void recordsImportRunCompletionAndPublishesAuditEvent() {
        UUID runId = importRuns.start("CVM", "FUND_NAV", Map.of("month", "2026-12"), "integration-test");
        importRuns.complete(runId, 10, 8, 1, 1, 0);

        assertThat(jdbc.queryForObject(
                "select status from market_data_import_runs where id = ?", String.class, runId))
                .isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForObject(
                "select records_received from market_data_import_runs where id = ?", Long.class, runId))
                .isEqualTo(10L);
        assertThat(jdbc.queryForObject(
                "select parameters ->> 'month' from market_data_import_runs where id = ?", String.class, runId))
                .isEqualTo("2026-12");
        assertThat(count("market_data_outbox_events")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select event_type from market_data_outbox_events", String.class))
                .isEqualTo("market.data.import.completed");
    }


    @Test
    void persistsCOTAHISTUploadQueueAndRecoversExpiredWorkerLease() {
        UUID runId = UUID.randomUUID();
        importRuns.startUpload(runId, "ledgerflow-cotahist-imports",
                "cotahist/" + runId + "/COTAHIST_A2026.ZIP",
                "COTAHIST_A2026.ZIP", "application/zip", 109_000_000L, "integration-test");

        assertThat(jdbc.queryForObject(
                "select status from market_data_import_runs where id = ?", String.class, runId))
                .isEqualTo("UPLOADING");

        importRuns.queueUploaded(runId, 123L, "base64-crc32c", 109_000_000L, "application/zip");
        assertThat(jdbc.queryForObject(
                "select status from market_data_import_runs where id = ?", String.class, runId))
                .isEqualTo("QUEUED");

        assertThat(importRuns.claimForProcessing(runId)).isTrue();
        assertThat(importRuns.claimForProcessing(runId)).isFalse();

        importRuns.releaseForRetry(runId);
        assertThat(jdbc.queryForObject(
                "select status from market_data_import_runs where id = ?", String.class, runId))
                .isEqualTo("QUEUED");
        assertThat(importRuns.claimForProcessing(runId)).isTrue();

        importRuns.progress(runId, 2_000, 1_900, 50, 40, 10);
        assertThat(jdbc.queryForObject(
                "select processing_lease_until is not null from market_data_import_runs where id = ?",
                Boolean.class, runId)).isTrue();

        importRuns.complete(runId, 2_000, 1_900, 50, 40, 10);
        assertThat(jdbc.queryForObject(
                "select status from market_data_import_runs where id = ?", String.class, runId))
                .isEqualTo("PARTIAL");
        assertThat(jdbc.queryForObject(
                "select processing_lease_until is null from market_data_import_runs where id = ?",
                Boolean.class, runId)).isTrue();
    }

    @Test
    void expiresAbandonedCOTAHISTUploadSessionsAndRecordsFailureEvent() {
        UUID runId = UUID.randomUUID();
        importRuns.startUpload(runId, "ledgerflow-cotahist-imports",
                "cotahist/" + runId + "/COTAHIST_A2026.ZIP",
                "COTAHIST_A2026.ZIP", "application/zip", 109_000_000L, "integration-test");
        jdbc.update("update market_data_import_runs set started_at = ? where id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(7_200)), runId);

        importRuns.expireStaleUploads(java.time.Duration.ofMinutes(40));

        assertThat(jdbc.queryForObject(
                "select status from market_data_import_runs where id = ?", String.class, runId))
                .isEqualTo("FAILED");
        assertThat(jdbc.queryForObject(
                "select error_summary from market_data_import_runs where id = ?", String.class, runId))
                .contains("expired");
        assertThat(jdbc.queryForObject(
                "select event_type from market_data_outbox_events where aggregate_id = ?",
                String.class, runId.toString()))
                .isEqualTo("market.data.import.failed");
    }

    @Test
    void importsEconomicIndicatorObservationsIdempotentlyAndCorrectsRetroactiveValues() {
        var first = indicatorImports.importObservation(
                "BCB_SGS", "BR:BCB:IPCA_MONTHLY", "IPCA", "% a.m.", "MONTHLY",
                "433", java.time.LocalDate.of(2026, 11, 1), new BigDecimal("0.36"),
                "BCB SGS OData series 433", Instant.parse("2026-12-28T18:00:00Z"));
        var unchanged = indicatorImports.importObservation(
                "BCB_SGS", "BR:BCB:IPCA_MONTHLY", "IPCA", "% a.m.", "MONTHLY",
                "433", java.time.LocalDate.of(2026, 11, 1), new BigDecimal("0.36"),
                "BCB SGS OData series 433", Instant.parse("2026-12-28T18:01:00Z"));
        var corrected = indicatorImports.importObservation(
                "BCB_SGS", "BR:BCB:IPCA_MONTHLY", "IPCA", "% a.m.", "MONTHLY",
                "433", java.time.LocalDate.of(2026, 11, 1), new BigDecimal("0.37"),
                "BCB SGS OData series 433 - corrected", Instant.parse("2026-12-28T18:02:00Z"));

        assertThat(first).isEqualTo(MarketDataIndicatorImportService.ImportOutcome.CREATED);
        assertThat(unchanged).isEqualTo(MarketDataIndicatorImportService.ImportOutcome.UNCHANGED);
        assertThat(corrected).isEqualTo(MarketDataIndicatorImportService.ImportOutcome.UPDATED);
        assertThat(count("market_data_indicators")).isEqualTo(1);
        assertThat(count("market_data_indicator_provider_series")).isEqualTo(1);
        assertThat(count("market_data_indicator_observations")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select value from market_data_indicator_observations", BigDecimal.class))
                .isEqualByComparingTo("0.37");
        assertThat(count("market_data_outbox_events")).isEqualTo(2);
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }
}
