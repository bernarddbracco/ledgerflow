package com.bracco.ledgerflow.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InstrumentObservationService;
import com.bracco.ledgerflow.instrument.InstrumentHasPositionsException;
import com.bracco.ledgerflow.instrument.PersonalInstrumentNameService;
import com.bracco.ledgerflow.instrument.InstrumentStatus;
import com.bracco.ledgerflow.instrument.InstrumentPriceService;
import com.bracco.ledgerflow.instrument.InstrumentService;
import com.bracco.ledgerflow.instrument.PriceOrigin;
import com.bracco.ledgerflow.instrument.PriceType;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorRepository;
import com.bracco.ledgerflow.investor.InvestorType;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers
@SpringBootTest(properties = {"app.kafka.enabled=false", "app.outbox.publisher.enabled=false",
        "spring.liquibase.enabled=true", "spring.jpa.hibernate.ddl-auto=validate"})
@Transactional
class PortfolioObservationIntegrationTest {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired UserRepository users;
    @Autowired InvestorRepository investors;
    @Autowired PortfolioRepository portfolios;
    @Autowired PortfolioPositionRepository positions;
    @Autowired InstrumentService instruments;
    @Autowired InstrumentPriceService sharedPrices;
    @Autowired InstrumentObservationService observations;
    @Autowired PersonalInstrumentNameService personalNames;
    @Autowired JdbcTemplate jdbc;
    @Autowired PortfolioPositionViewService views;
    @Autowired JsonMapper json;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    @Test
    void exposesEveryRouteUsedByThePortfolioWorkspaceContract() throws Exception {
        var routes = json.readValue(Files.readString(Path.of("frontend/src/contracts/portfolio-api.json")), Map.class);
        for (Object value : routes.values()) {
            var route = (Map<?, ?>) value;
            var path = (String) route.get("path");
            for (Object method : (List<?>) route.get("methods")) {
                boolean available = mappings.getHandlerMethods().keySet().stream().anyMatch(mapping ->
                        mapping.getPatternValues().contains(path)
                        && mapping.getMethodsCondition().getMethods().stream()
                                .anyMatch(requestMethod -> requestMethod.name().equals(method)));
                assertThat(available).as("%s %s", method, path).isTrue();
            }
        }
    }

    @Test
    void scopesAliasesToPortfoliosAndManualPricesToUsers() {
        var first = users.saveAndFlush(new User("First", null));
        var second = users.saveAndFlush(new User("Second", null));
        var firstInvestor = createInvestor(first);
        var secondInvestor = createInvestor(second);
        var firstPortfolio = portfolios.saveAndFlush(new Portfolio("First", "first", null, "BRL", first, firstInvestor));
        var secondPortfolio = portfolios.saveAndFlush(new Portfolio("Second", "second", null, "BRL", first, firstInvestor));
        var thirdPortfolio = portfolios.saveAndFlush(new Portfolio("Third", "third", null, "BRL", second, secondInvestor));
        var instrument = instruments.create("TEST" + UUID.randomUUID().toString().substring(0, 8),
                "Test instrument", AssetClass.EQUITY, "BRL", null, null, null, null);
        var firstPosition = new PortfolioPosition(firstPortfolio, instrument, "BRL");
        var secondPosition = new PortfolioPosition(secondPortfolio, instrument, "BRL");
        var thirdPosition = new PortfolioPosition(thirdPortfolio, instrument, "BRL");
        for (var position : new PortfolioPosition[] {firstPosition, secondPosition, thirdPosition}) {
            position.apply(InvestmentTransactionSide.BUY, new BigDecimal("5"), new BigDecimal("100"),
                    UUID.randomUUID(), Instant.now());
            positions.saveAndFlush(position);
        }
        var date = LocalDate.of(2025, 6, 10);
        var timestamp = Instant.parse("2025-06-10T18:00:00Z");
        sharedPrices.importProviderPrice(instrument.getId(), new BigDecimal("25"), "BRL", "TEST",
                "test-reference", PriceOrigin.OFFICIAL_PROVIDER, PriceType.CLOSE, null, timestamp, timestamp);

        observations.nameForPortfolio(firstPortfolio.getId(), instrument.getId(), "First portfolio alias");
        observations.nameForPortfolio(secondPortfolio.getId(), instrument.getId(), "Second portfolio alias");
        observations.nameForPortfolio(thirdPortfolio.getId(), instrument.getId(), "Third portfolio alias");
        personalNames.set(first.getId(), instrument.getId(), "First user's personal name");
        personalNames.set(second.getId(), instrument.getId(), "Second user's personal name");

        observations.recordManualPrice(first.getId(), instrument.getId(), new BigDecimal("22"), "BRL", date, "Statement");
        observations.recordManualPrice(second.getId(), instrument.getId(), new BigDecimal("23"), "BRL", date, "Estimate");

        var policy = ValuationPriceSelection.Policy.PREFER_PERSONAL;
        var firstView = views.getPositions(firstPortfolio.getId(), first.getId(), date, policy).getFirst();
        var secondView = views.getPositions(secondPortfolio.getId(), first.getId(), date, policy).getFirst();
        var thirdView = views.getPositions(thirdPortfolio.getId(), second.getId(), date, policy).getFirst();

        assertThat(firstView.instrumentAlias()).isEqualTo("First portfolio alias");
        assertThat(secondView.instrumentAlias()).isEqualTo("Second portfolio alias");
        assertThat(thirdView.instrumentAlias()).isEqualTo("Third portfolio alias");
        assertThat(firstView.marketValue()).isEqualByComparingTo("110");
        assertThat(secondView.marketValue()).isEqualByComparingTo("110");
        assertThat(thirdView.marketValue()).isEqualByComparingTo("115");
        assertThat(firstView.priceSource()).isEqualTo(ValuationPriceSelection.Source.PERSONAL);

        var official = views.getPositions(firstPortfolio.getId(), first.getId(), date,
                ValuationPriceSelection.Policy.OFFICIAL_ONLY).getFirst();
        assertThat(official.marketValue()).isEqualByComparingTo("125");
        assertThat(official.priceAt()).isEqualTo(timestamp);
        assertThat(official.costBasis()).isEqualByComparingTo("100");
        assertThat(official.quantity()).isEqualByComparingTo("5");

        observations.recordManualPrice(first.getId(), instrument.getId(), new BigDecimal("24"), "BRL", date, "Correction");
        assertThat(views.getPositions(firstPortfolio.getId(), first.getId(), date, policy).getFirst().marketValue())
                .isEqualByComparingTo("120");
        assertThat(views.getPositions(secondPortfolio.getId(), first.getId(), date, policy).getFirst().marketValue())
                .isEqualByComparingTo("120");
        assertThat(views.getPositions(thirdPortfolio.getId(), second.getId(), date, policy).getFirst().marketValue())
                .isEqualByComparingTo("115");
        assertThat(views.getPositions(firstPortfolio.getId(), first.getId(), date,
                ValuationPriceSelection.Policy.OFFICIAL_ONLY).getFirst().marketValue()).isEqualByComparingTo("125");

        observations.removeAlias(firstPortfolio.getId(), instrument.getId());
        assertThat(views.getPositions(firstPortfolio.getId(), first.getId(), date, policy).getFirst().instrumentAlias())
                .isEqualTo("First user's personal name");
        assertThat(views.getPositions(secondPortfolio.getId(), first.getId(), date, policy).getFirst().instrumentAlias())
                .isEqualTo("Second portfolio alias");
        assertThat(instruments.getById(instrument.getId()).getName()).isEqualTo("Test instrument");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> instruments.deactivate(instrument.getId()))
                .isInstanceOf(InstrumentHasPositionsException.class);
    }

    @Test
    void removesAnUnusedInstrumentWithoutDeletingItsHistory() {
        var instrument = instruments.create("EMPTY" + UUID.randomUUID().toString().substring(0, 8),
                "Unused instrument", AssetClass.EQUITY, "BRL", null, null, null, null);
        assertThat(instruments.deactivate(instrument.getId()).getStatus()).isEqualTo(InstrumentStatus.INACTIVE);
        assertThat(instruments.getById(instrument.getId()).getId()).isEqualTo(instrument.getId());
    }

    @Test
    void databaseAllowsChangingAnInstrumentCodeForAuthorizedApplicationUpdates() {
        var instrument = instruments.create("LOCK" + UUID.randomUUID().toString().substring(0, 8),
                "Editable instrument", AssetClass.EQUITY, "BRL", null, null, null, null);
        jdbc.update("update investment_instruments set code = ? where id = ?", "OTHER", instrument.getId());
        assertThat(jdbc.queryForObject(
                "select code from investment_instruments where id = ?", String.class, instrument.getId()))
                .isEqualTo("OTHER");
    }

    private Investor createInvestor(User owner) {
        String suffix = UUID.randomUUID().toString();
        return investors.saveAndFlush(new Investor(
                owner, InvestorType.INDIVIDUAL, "Test investor " + suffix,
                "test-investor-" + suffix, null, null, null));
    }
}
