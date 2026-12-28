package com.bracco.ledgerflow.marketdata;

import static org.assertj.core.api.Assertions.assertThat;

import com.bracco.ledgerflow.marketdata.outbox.MarketDataOutboxService;
import java.util.Map;
import java.util.UUID;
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

    @BeforeEach
    void clearOutbox() {
        jdbc.update("delete from market_data_outbox_events");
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

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }
}
