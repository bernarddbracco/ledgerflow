package com.bracco.ledgerflow.instrument;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioPosition;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import com.bracco.ledgerflow.portfolio.InvestmentPositionProjectionService;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorRepository;
import com.bracco.ledgerflow.investor.InvestorType;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import com.bracco.ledgerflow.referenceindex.EconomicIndicatorProjectionService;
import com.bracco.ledgerflow.outbox.DomainEventKafkaConsumer;
import com.bracco.ledgerflow.outbox.ProcessedDomainEventService;
import com.bracco.ledgerflow.outbox.UnmatchedMarketPriceEventService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "app.kafka.consumer.enabled=false",
        "app.outbox.publisher.enabled=false",
        "spring.liquibase.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "management.otlp.metrics.export.enabled=false"
})
@Transactional
class MarketPriceProjectionIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired private UserRepository users;
    @Autowired private InvestorRepository investors;
    @Autowired private PortfolioRepository portfolios;
    @Autowired private PortfolioPositionRepository positions;
    @Autowired private InstrumentService instruments;
    @Autowired private MarketPriceProjectionService projection;
    @Autowired private ProcessedDomainEventService processedEventService;
    @Autowired private InvestmentPositionProjectionService positionProjection;
    @Autowired private UnmatchedMarketPriceEventService unmatchedMarketPriceEventService;
    @Autowired private EconomicIndicatorProjectionService indicatorProjection;
    @Autowired private JsonMapper json;
    @Autowired private JdbcTemplate jdbc;


    @Test
    void projectsAndCorrectsOfficialEconomicIndicatorObservationsIdempotently() throws Exception {
        var first = json.readTree("""
                {"data":{
                  "canonicalCode":"BR:BCB:IPCA_MONTHLY",
                  "indicatorName":"Índice nacional de preços ao consumidor-amplo (IPCA)",
                  "providerCode":"BCB_SGS",
                  "sourceRecordKey":"433|2026-11-01",
                  "referenceDate":"2026-11-01",
                  "value":"0.36",
                  "unit":"% a.m.",
                  "observedAt":"2026-12-28T18:00:00Z"
                }}
                """);
        var correction = json.readTree("""
                {"data":{
                  "canonicalCode":"BR:BCB:IPCA_MONTHLY",
                  "indicatorName":"Índice nacional de preços ao consumidor-amplo (IPCA)",
                  "providerCode":"BCB_SGS",
                  "sourceRecordKey":"433|2026-11-01",
                  "referenceDate":"2026-11-01",
                  "value":"0.37",
                  "unit":"% a.m.",
                  "observedAt":"2026-12-28T18:10:00Z"
                }}
                """);

        indicatorProjection.applyMarketIndicatorObservationUpdated(first);
        indicatorProjection.applyMarketIndicatorObservationUpdated(correction);

        assertThat(jdbc.queryForObject(
                "select count(*) from market_data_indicator_observations where provider_code = 'BCB_SGS'",
                Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select value from market_data_indicator_observations where source_record_key = '433|2026-11-01'",
                BigDecimal.class)).isEqualByComparingTo("0.37");
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void quarantinesProviderPricesForInstrumentsNotYetOnboardedInCore() throws Exception {
        UUID marketDataInstrumentId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        var event = json.readTree("""
                {
                  "eventId": "%s",
                  "eventType": "market.price.updated",
                  "aggregateId": "%s",
                  "occurredAt": "2026-12-28T18:00:00Z",
                  "data": {
                    "instrumentId": "%s",
                    "marketDataInstrumentId": "%s",
                    "canonicalKey": "BR:B3:UNMAPPED1",
                    "instrumentType": "EQUITY",
                    "instrumentName": "Not onboarded in Core",
                    "providerCode": "B3_COTAHIST",
                    "providerIdentifier": "UNMAPPED1",
                    "identifierType": "TICKER",
                    "price": "42.5000000000",
                    "currency": "BRL",
                    "priceType": "CLOSE",
                    "effectiveAt": "2026-12-28T00:00:00Z",
                    "observedAt": "2026-12-28T18:00:00Z"
                  }
                }
                """.formatted(eventId, marketDataInstrumentId, marketDataInstrumentId, marketDataInstrumentId));

        assertThatThrownBy(() -> projection.applyMarketPriceUpdated(event))
                .isInstanceOf(UnmappedMarketDataInstrumentException.class);

        new DomainEventKafkaConsumer(json, processedEventService, positionProjection, projection,
                indicatorProjection, unmatchedMarketPriceEventService).consume(event.toString());

        assertThat(jdbc.queryForObject(
                "select count(*) from unmatched_market_price_events where event_id = ? and status = 'WAITING_FOR_INSTRUMENT'",
                Long.class, eventId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select count(*) from processed_domain_events where id = ?",
                Long.class, eventId)).isZero();
        assertThat(jdbc.queryForObject(
                "select count(*) from portfolio_positions where instrument_id = ?",
                Long.class, marketDataInstrumentId)).isZero();
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void replaysQuarantinedPriceAfterInstrumentIsOnboarded() throws Exception {
        UUID marketDataInstrumentId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        var event = json.readTree("""
                {
                  "eventId": "%s",
                  "eventType": "market.price.updated",
                  "aggregateId": "%s",
                  "occurredAt": "2026-12-28T18:00:00Z",
                  "data": {
                    "instrumentId": "%s",
                    "marketDataInstrumentId": "%s",
                    "canonicalKey": "BR:B3:REPLAY1",
                    "instrumentType": "EQUITY",
                    "instrumentName": "Replay test instrument",
                    "providerCode": "B3_COTAHIST",
                    "providerIdentifier": "REPLAY1",
                    "identifierType": "TICKER",
                    "isin": "BRREPLAY0001",
                    "price": "42.5000000000",
                    "currency": "BRL",
                    "priceType": "CLOSE",
                    "effectiveAt": "2026-12-28T00:00:00Z",
                    "observedAt": "2026-12-28T18:00:00Z"
                  }
                }
                """.formatted(eventId, marketDataInstrumentId, marketDataInstrumentId, marketDataInstrumentId));

        new DomainEventKafkaConsumer(json, processedEventService, positionProjection, projection,
                indicatorProjection, unmatchedMarketPriceEventService).consume(event.toString());
        assertThat(jdbc.queryForObject(
                "select count(*) from unmatched_market_price_events where event_id = ? and status = 'WAITING_FOR_INSTRUMENT'",
                Long.class, eventId)).isEqualTo(1L);

        instruments.create("REPLAY1", "Replay test instrument", AssetClass.EQUITY,
                "BRL", "BRREPLAY0001", "Test issuer", "B3", null);
        unmatchedMarketPriceEventService.replay(eventId);

        assertThat(jdbc.queryForObject(
                "select count(*) from processed_domain_events where id = ?",
                Long.class, eventId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select status from unmatched_market_price_events where event_id = ?",
                String.class, eventId)).isEqualTo("REPLAYED");
        assertThat(jdbc.queryForObject(
                "select count(*) from instrument_prices where source = 'B3_COTAHIST' and instrument_id = (select id from investment_instruments where normalized_code = 'replay1')",
                Long.class)).isEqualTo(1L);
    }

    @Test
    void mapsB3TickerToCoreInstrumentAndUpdatesPortfolioPosition() throws Exception {
        User user = users.saveAndFlush(new User("B3 Market Data Projection", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("B3 Projection", "b3-projection-" + UUID.randomUUID(), null, "BRL", user, createInvestor(user)));
        InvestmentInstrument instrument = instruments.create(
                "PETR4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", "BRPETRACNPR6", "Petrobras", "B3", null);
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");
        position.apply(InvestmentTransactionSide.BUY, new BigDecimal("10"), new BigDecimal("30"),
                UUID.randomUUID(), Instant.parse("2026-12-28T17:00:00Z"));
        positions.saveAndFlush(position);

        UUID marketDataInstrumentId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        var event = json.readTree("""
                {
                  "eventId": "%s",
                  "eventType": "market.price.updated",
                  "aggregateId": "%s",
                  "occurredAt": "2026-12-28T18:00:00Z",
                  "data": {
                    "instrumentId": "%s",
                    "marketDataInstrumentId": "%s",
                    "canonicalKey": "BR:B3:PETR4",
                    "instrumentType": "EQUITY",
                    "instrumentName": "Petrobras PN (PETR4)",
                    "providerCode": "B3_COTAHIST",
                    "providerIdentifier": "PETR4",
                    "isin": "BRPETRACNPR6",
                    "identifierType": "TICKER",
                    "price": "42.5000000000",
                    "currency": "BRL",
                    "priceType": "CLOSE",
                    "effectiveAt": "2026-12-28T00:00:00Z",
                    "observedAt": "2026-12-28T18:00:00Z"
                  }
                }
                """.formatted(eventId, marketDataInstrumentId, marketDataInstrumentId, marketDataInstrumentId));

        projection.applyMarketPriceUpdated(event);

        assertThat(jdbc.queryForObject(
                "select market_price from portfolio_positions where id = ?",
                BigDecimal.class, position.getId())).isEqualByComparingTo("42.50000000");
        assertThat(jdbc.queryForObject(
                "select market_value from portfolio_positions where id = ?",
                BigDecimal.class, position.getId())).isEqualByComparingTo("425.00000000");
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void quarantinesB3PriceWhenTickerMatchesButIsinDoesNot() throws Exception {
        User user = users.saveAndFlush(new User("B3 ISIN Validation", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("B3 ISIN Validation", "b3-isin-" + UUID.randomUUID(), null, "BRL", user, createInvestor(user)));
        InvestmentInstrument instrument = instruments.create(
                "ZTEST4", "Petrobras PN", AssetClass.EQUITY,
                "BRL", "BRPETRACNPR6", "Petrobras", "B3", null);
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");
        position.apply(InvestmentTransactionSide.BUY, new BigDecimal("10"), new BigDecimal("30"),
                UUID.randomUUID(), Instant.parse("2026-12-28T17:00:00Z"));
        positions.saveAndFlush(position);

        UUID marketDataInstrumentId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        var event = json.readTree("""
                {
                  "eventId": "%s",
                  "eventType": "market.price.updated",
                  "aggregateId": "%s",
                  "occurredAt": "2026-12-28T18:00:00Z",
                  "data": {
                    "instrumentId": "%s",
                    "marketDataInstrumentId": "%s",
                    "canonicalKey": "BR:B3:ZTEST4",
                    "instrumentType": "EQUITY",
                    "instrumentName": "Different security reusing ZTEST4",
                    "providerCode": "B3_COTAHIST",
                    "providerIdentifier": "ZTEST4",
                    "isin": "BR0000000000",
                    "identifierType": "TICKER",
                    "price": "42.5000000000",
                    "currency": "BRL",
                    "priceType": "CLOSE",
                    "effectiveAt": "2026-12-28T00:00:00Z",
                    "observedAt": "2026-12-28T18:00:00Z"
                  }
                }
                """.formatted(eventId, marketDataInstrumentId, marketDataInstrumentId, marketDataInstrumentId));

        new DomainEventKafkaConsumer(json, processedEventService, positionProjection, projection,
                indicatorProjection, unmatchedMarketPriceEventService).consume(event.toString());

        assertThat(jdbc.queryForObject(
                "select status from unmatched_market_price_events where event_id = ?",
                String.class, eventId)).isEqualTo("NEEDS_REVIEW");
        assertThat(jdbc.queryForObject(
                "select count(*) from processed_domain_events where id = ?",
                Long.class, eventId)).isZero();
        assertThat(jdbc.queryForObject(
                "select market_price from portfolio_positions where id = ?",
                BigDecimal.class, position.getId())).isNull();
    }

    @Test
    void mapsTesouroProviderIdentifierToCoreInstrumentAndUpdatesPortfolioPosition() throws Exception {
        User user = users.saveAndFlush(new User("Market Data Projection", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Projection", "projection-" + UUID.randomUUID(), null, "BRL", user, createInvestor(user)));
        InvestmentInstrument instrument = instruments.create(
                "NTN-B-PRINCIPAL", "Tesouro IPCA+ 2035", AssetClass.FIXED_INCOME,
                "BRL", null, "Tesouro Nacional", "TESOURO DIRETO", LocalDate.of(2035, 1, 1));
        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");
        position.apply(InvestmentTransactionSide.BUY, new BigDecimal("10"), new BigDecimal("1000"),
                UUID.randomUUID(), Instant.parse("2026-12-28T17:00:00Z"));
        positions.saveAndFlush(position);

        UUID marketDataInstrumentId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        var event = json.readTree("""
                {
                  "eventId": "%s",
                  "eventType": "market.price.updated",
                  "aggregateId": "%s",
                  "occurredAt": "2026-12-28T18:00:00Z",
                  "data": {
                    "instrumentId": "%s",
                    "marketDataInstrumentId": "%s",
                    "canonicalKey": "BR:TESOURO_DIRETO:IPCA:20350101",
                    "instrumentType": "FIXED_INCOME",
                    "instrumentName": "Tesouro IPCA+ 2035",
                    "providerCode": "TESOURO_DIRETO",
                    "providerIdentifier": "IPCA:20350101",
                    "identifierType": "TITLE_MATURITY",
                    "price": "101.2500000000",
                    "currency": "BRL",
                    "priceType": "MARK_TO_MARKET",
                    "effectiveAt": "2026-12-28T00:00:00Z",
                    "observedAt": "2026-12-28T18:00:00Z"
                  }
                }
                """.formatted(eventId, marketDataInstrumentId, marketDataInstrumentId, marketDataInstrumentId));

        projection.applyMarketPriceUpdated(event);

        assertThat(jdbc.queryForObject(
                "select market_price from portfolio_positions where id = ?",
                BigDecimal.class, position.getId())).isEqualByComparingTo("101.25000000");
        assertThat(jdbc.queryForObject(
                "select market_value from portfolio_positions where id = ?",
                BigDecimal.class, position.getId())).isEqualByComparingTo("1012.50000000");
        assertThat(jdbc.queryForObject(
                "select count(*) from instrument_prices where instrument_id = ? and source = 'TESOURO_DIRETO'",
                Long.class, instrument.getId())).isEqualTo(1L);
    }

    @Test
    void storesSemiannualNtnbProviderPriceEvenWhenInstrumentHasNoPortfolioPosition() throws Exception {
        InvestmentInstrument instrument = instruments.create(
                "NTN-B", "Tesouro IPCA+ com Juros Semestrais 2035", AssetClass.FIXED_INCOME,
                "BRL", null, "Tesouro Nacional", "TESOURO DIRETO", LocalDate.of(2035, 5, 15));

        UUID marketDataInstrumentId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        var event = json.readTree("""
                {
                  "eventId": "%s",
                  "eventType": "market.price.updated",
                  "aggregateId": "%s",
                  "occurredAt": "2026-12-29T12:00:00Z",
                  "data": {
                    "instrumentId": "%s",
                    "marketDataInstrumentId": "%s",
                    "canonicalKey": "BR:TESOURO_DIRETO:IPCA-JS:20350515",
                    "instrumentType": "FIXED_INCOME",
                    "instrumentName": "Tesouro IPCA+ com Juros Semestrais 2035",
                    "providerCode": "TESOURO_DIRETO",
                    "providerIdentifier": "IPCA-JS:20350515",
                    "identifierType": "TITLE_MATURITY",
                    "price": 4125.75,
                    "currency": "BRL",
                    "priceType": "MARK_TO_MARKET",
                    "effectiveAt": "2026-12-29T00:00:00Z",
                    "observedAt": "2026-12-29T12:00:00Z"
                  }
                }
                """.formatted(eventId, marketDataInstrumentId, marketDataInstrumentId, marketDataInstrumentId));

        projection.applyMarketPriceUpdated(event);

        var revisedEvent = json.readTree(event.toString()
                .replace(eventId.toString(), UUID.randomUUID().toString())
                .replace("4125.75", "4130.00")
                .replace("2026-12-29T12:00:00Z", "2026-12-29T12:05:00Z"));
        projection.applyMarketPriceUpdated(revisedEvent);

        assertThat(jdbc.queryForObject(
                "select count(*) from instrument_prices where instrument_id = ? and source = 'TESOURO_DIRETO'",
                Long.class, instrument.getId())).isEqualTo(2L);
        assertThat(jdbc.queryForObject(
                "select count(*) from instrument_prices where instrument_id = ? and status = 'ACTIVE'",
                Long.class, instrument.getId())).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select price from instrument_prices where instrument_id = ? and status = 'ACTIVE'",
                BigDecimal.class, instrument.getId())).isEqualByComparingTo("4130.00000000");
        assertThat(jdbc.queryForObject(
                "select count(*) from instrument_price_audit_logs where actor = 'SYSTEM_MARKET_DATA'",
                Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select count(*) from portfolio_positions where instrument_id = ?",
                Long.class, instrument.getId())).isZero();
    }

    @Test
    void mapsCvmFundPriceByOfficialRegistrationIdAndUpdatesPortfolioPosition() throws Exception {
        User user = users.saveAndFlush(new User("CVM Market Data Projection", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("CVM Projection", "cvm-projection-" + UUID.randomUUID(), null, "BRL", user, createInvestor(user)));
        InvestmentInstrument instrument = instruments.create(
                "CVM-F-REG-2026-001", "Fundo CVM Teste", AssetClass.INVESTMENT_FUND,
                "BRL", null, "CVM", null, null, null, FundType.OTHER);
        instrument.assignCvmCnpj("12345678000195");
        instrument.assignCvmIdentity("REG-2026-001", null, null);
        instruments.registerOfficialIdentifier(instrument.getId(),
                InstrumentIdentifier.Kind.CVM_FUND_REGISTRATION, "REG-2026-001");

        PortfolioPosition position = new PortfolioPosition(portfolio, instrument, "BRL");
        position.apply(InvestmentTransactionSide.BUY, new BigDecimal("100"), new BigDecimal("1.00"),
                UUID.randomUUID(), Instant.parse("2026-12-28T17:00:00Z"));
        positions.saveAndFlush(position);

        UUID marketDataInstrumentId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        var event = json.readTree("""
                {
                  "eventId": "%s",
                  "eventType": "market.price.updated",
                  "aggregateId": "%s",
                  "occurredAt": "2026-12-29T18:00:00Z",
                  "data": {
                    "instrumentId": "%s",
                    "marketDataInstrumentId": "%s",
                    "canonicalKey": "BR:CVM:FUND:REG-2026-001",
                    "instrumentType": "FUND",
                    "instrumentName": "Fundo CVM Teste",
                    "providerCode": "CVM",
                    "providerIdentifier": "REG-2026-001",
                    "identifierType": "CVM_FUND_REGISTRATION",
                    "sourceRecordKey": "CVM_FUND_REGISTRATION:REG-2026-001|2026-12-29|VL_QUOTA",
                    "providerReference": "FUND|REG-2026-001|2026-12-29",
                    "methodology": "CVM Informe Diário VL_QUOTA",
                    "price": "1.2350000000",
                    "currency": "BRL",
                    "priceType": "NAV",
                    "effectiveAt": "2026-12-29T00:00:00Z",
                    "observedAt": "2026-12-29T18:00:00Z"
                  }
                }
                """.formatted(eventId, marketDataInstrumentId,
                marketDataInstrumentId, marketDataInstrumentId));

        projection.applyMarketPriceUpdated(event);

        assertThat(jdbc.queryForObject(
                "select market_price from portfolio_positions where id = ?",
                BigDecimal.class, position.getId())).isEqualByComparingTo("1.23500000");
        assertThat(jdbc.queryForObject(
                "select market_value from portfolio_positions where id = ?",
                BigDecimal.class, position.getId())).isEqualByComparingTo("123.50000000");
        assertThat(jdbc.queryForObject(
                "select count(*) from instrument_prices where instrument_id = ? and source = 'CVM' and price_type = 'NAV'",
                Long.class, instrument.getId())).isEqualTo(1L);
    }


    private Investor createInvestor(User owner) {
        String suffix = UUID.randomUUID().toString();
        return investors.saveAndFlush(new Investor(
                owner, InvestorType.INDIVIDUAL, "Test investor " + suffix,
                "test-investor-" + suffix, null, null, null));
    }
}
