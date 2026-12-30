package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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

    @MockitoBean
    private CvmDailyQuoteIdentityResolver identityResolver;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void configureOfficialIdentityResolutionFixture() {
        when(identityResolver.resolve(any(CvmDailyFundQuote.class))).thenAnswer(invocation -> {
            CvmDailyFundQuote quote = invocation.getArgument(0);
            String fundId = "LIVE-F-" + quote.fundCnpj();
            String classId = "LIVE-C-" + quote.fundCnpj() + "-" + quote.cnpj();
            String subclassId = "LIVE-S-" + quote.subclassId();
            String entityId = switch (quote.entityType()) {
                case "FUND" -> fundId;
                case "CLASS" -> classId;
                case "SUBCLASS" -> subclassId;
                default -> throw new IllegalArgumentException("Unsupported test CVM entity type");
            };
            return new CvmDailyQuoteIdentityResolver.RegisteredIdentity(
                    quote.entityType(), entityId,
                    fundId, "FUND".equals(quote.entityType()) ? null : classId,
                    "SUBCLASS".equals(quote.entityType()) ? subclassId : null,
                    quote.fundCnpj(), quote.classLevel() ? quote.cnpj() : null,
                    "CVM live test " + entityId);
        });
    }

    @Test
    void downloadsOfficialCvmZipAndPersistsLatestDailyNavAndNetAssets() {
        var result = adapter.importLatest("github-actions-live-smoke");

        assertThat(result.recordsReceived()).isPositive();
        assertThat(result.recordsInserted() + result.recordsUpdated() + result.recordsSkipped()).isPositive();
        assertThat(jdbc.queryForObject("select count(*) from market_prices where provider_code = 'CVM'", Long.class))
                .isPositive();
        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_indicator_observations where provider_code = 'CVM'", Long.class))
                .isPositive();
        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_instrument_identifiers where provider_code = 'CVM' and identifier_type in ('CVM_FUND_REGISTRATION', 'CVM_CLASS_REGISTRATION', 'CVM_SUBCLASS')",
                Long.class)).isPositive();

        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_import_runs where provider_code = 'CVM'", Long.class))
                .isEqualTo(1L);
    }
}
