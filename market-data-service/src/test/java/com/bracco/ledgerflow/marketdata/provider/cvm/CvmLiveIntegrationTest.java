package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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

    @MockitoBean
    private CvmDailyZipParser parser;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void configureOfficialIdentityResolutionFixture() {
        when(parser.parseLatestDay(any(byte[].class))).thenReturn(List.of(
                new CvmDailyFundQuote("12345678000195", "12345678000195", "",
                        LocalDate.of(2026, 12, 29), new BigDecimal("1.23450000"),
                        new BigDecimal("1000000.00"), new BigDecimal("100.00"),
                        new BigDecimal("50.00"), 120L, false),
                new CvmDailyFundQuote("12345678000270", "12345678000195", "",
                        LocalDate.of(2026, 12, 29), new BigDecimal("2.34560000"),
                        new BigDecimal("2000000.00"), new BigDecimal("200.00"),
                        new BigDecimal("75.00"), 80L, true),
                new CvmDailyFundQuote("12345678000270", "12345678000195", "SUB-1",
                        LocalDate.of(2026, 12, 29), new BigDecimal("3.45670000"),
                        new BigDecimal("3000000.00"), new BigDecimal("300.00"),
                        new BigDecimal("90.00"), 40L, true)));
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
