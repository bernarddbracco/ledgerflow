package com.bracco.ledgerflow.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.account.AccountType;
import com.bracco.ledgerflow.institution.FinancialInstitution;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.investment.InvestmentTransaction;
import com.bracco.ledgerflow.investment.InvestmentTransactionRepository;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.institution.FinancialInstitutionRepository;
import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false",
        "app.outbox.publisher.enabled=false",
        "spring.liquibase.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@Transactional
class PortfolioCashLedgerAccountIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired UserRepository users;
    @Autowired PortfolioRepository portfolios;
    @Autowired AccountRepository accounts;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired FinancialInstitutionRepository institutions;
    @Autowired PortfolioCashLedgerService cashLedger;
    @Autowired InvestmentInstrumentRepository instruments;
    @Autowired InvestmentTransactionRepository transactions;
    @Autowired InvestmentLotRepository lots;
    @Autowired InvestmentPositionProjectionService projections;
    @Autowired JsonMapper jsonMapper;

    @Test
    void shouldAssignOtherInstitutionWhenAccountIsPersistedWithoutInstitution() {
        User owner = users.saveAndFlush(new User("Default institution owner", null));
        Account account = accounts.saveAndFlush(new Account(
                "ACC-" + UUID.randomUUID(), "Default institution owner",
                BigDecimal.ZERO.setScale(2), owner, null, "BRL", AccountType.CHECKING));

        String catalogKey = jdbcTemplate.queryForObject("""
                SELECT institution.catalog_key
                  FROM accounts account
                  JOIN financial_institutions institution ON institution.id = account.institution_id
                 WHERE account.id = ?
                """, String.class, account.getId());

        assertThat(catalogKey).isEqualTo("OTHER");
    }

    @Test
    void shouldPersistSourceAndDestinationAccountsOnCashEntries() {
        User owner = users.saveAndFlush(new User("Cash account owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Cash account portfolio", "account links", null, "BRL", owner));
        FinancialInstitution institution = createInstitution();

        Account source = createAccount(owner, institution, "BRL");
        Account destination = createAccount(owner, institution, "BRL");

        var contribution = cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.CONTRIBUTION, LocalDate.of(2026, 12, 27),
                        "BRL", new BigDecimal("100.00"), "Portfolio funding", "Bank transfer",
                        null, source.getId(), null));

        var withdrawal = cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.WITHDRAWAL, LocalDate.of(2026, 12, 27),
                        "BRL", new BigDecimal("25.00"), "Portfolio withdrawal", "Transfer out",
                        null, null, destination.getId()));

        var storedEntries = cashLedger.getEntries(portfolio.getId(), owner.getId(), "BRL");
        assertThat(storedEntries).filteredOn(entry -> entry.id().equals(contribution.id()))
                .singleElement().satisfies(entry -> {
                    assertThat(entry.sourceAccountId()).isEqualTo(source.getId());
                    assertThat(entry.destinationAccountId()).isNull();
                });
        assertThat(storedEntries).filteredOn(entry -> entry.id().equals(withdrawal.id()))
                .singleElement().satisfies(entry -> {
                    assertThat(entry.sourceAccountId()).isNull();
                    assertThat(entry.destinationAccountId()).isEqualTo(destination.getId());
                });
    }

    @Test
    void shouldLinkInvestmentBuyCashImpactToItsSettlementAccount() throws Exception {
        User owner = users.saveAndFlush(new User("Investment account owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Investment account portfolio", "settlement account", null, "BRL", owner));
        FinancialInstitution institution = createInstitution();
        Account settlementAccount = createAccount(owner, institution, "BRL");
        InvestmentInstrument instrument = instruments.saveAndFlush(new InvestmentInstrument(
                "TST" + UUID.randomUUID().toString().substring(0, 8),
                "test" + UUID.randomUUID().toString().substring(0, 8),
                "Settlement Account Test Asset", AssetClass.EQUITY,
                "BRL", null, "Test issuer", "B3", null));
        LocalDate settlementDate = LocalDate.of(2026, 12, 27);
        InvestmentTransaction transaction = transactions.saveAndFlush(new InvestmentTransaction(
                owner, portfolio, instrument, settlementAccount, InvestmentTransactionSide.BUY,
                new BigDecimal("2.00000000"), new BigDecimal("50.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("100.00000000"),
                new BigDecimal("100.00000000"), "BRL", settlementDate, settlementDate,
                "cash-account-" + UUID.randomUUID(), "test-fingerprint"));

        UUID eventId = UUID.randomUUID();
        Instant occurredAt = Instant.now();
        String payload = """
                {
                  "eventId": "%s",
                  "eventType": "investment.transaction.created",
                  "occurredAt": "%s",
                  "data": {
                    "ownerId": "%s",
                    "portfolioId": "%s",
                    "instrumentId": "%s",
                    "transactionId": "%s",
                    "side": "BUY",
                    "quantity": "2.00000000",
                    "netAmount": "100.00000000",
                    "currency": "BRL"
                  }
                }
                """.formatted(eventId, occurredAt, owner.getId(), portfolio.getId(),
                instrument.getId(), transaction.getId());

        projections.applyInvestmentTransactionCreated(jsonMapper.readTree(payload));

        var storedCashEntries = cashLedger.getEntries(portfolio.getId(), owner.getId(), "BRL");
        assertThat(storedCashEntries).filteredOn(entry -> transaction.getId().equals(entry.sourceTransactionId()))
                .singleElement().satisfies(entry -> {
                    assertThat(entry.entryType()).isEqualTo("INVESTMENT_BUY");
                    assertThat(entry.sourceAccountId()).isEqualTo(settlementAccount.getId());
                    assertThat(entry.destinationAccountId()).isNull();
                });
    }

    @Test
    void shouldLinkManualCashEntryToAnAssetHeldInTheSelectedPortfolio() {
        User owner = users.saveAndFlush(new User("Cash asset owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Cash asset portfolio", "asset link", null, "BRL", owner));
        FinancialInstitution institution = createInstitution();
        Account account = createAccount(owner, institution, "BRL");
        InvestmentInstrument instrument = instruments.saveAndFlush(new InvestmentInstrument(
                "CASH" + UUID.randomUUID().toString().substring(0, 8),
                "cash" + UUID.randomUUID().toString().substring(0, 8),
                "Cash-linked asset", AssetClass.EQUITY, "BRL", null, "Issuer", "B3", null));
        InvestmentTransaction purchase = transactions.saveAndFlush(new InvestmentTransaction(
                owner, portfolio, instrument, account, InvestmentTransactionSide.BUY,
                new BigDecimal("1.00000000"), new BigDecimal("100.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("100.00000000"),
                new BigDecimal("100.00000000"), "BRL",
                LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 28),
                "cash-asset-" + UUID.randomUUID(), "cash-asset-fingerprint"));
        lots.saveAndFlush(new InvestmentLot(purchase));

        var entry = cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.INTEREST, LocalDate.of(2026, 12, 28),
                        "BRL", new BigDecimal("2.50"), "Coupon", "Interest received",
                        instrument.getId(), null, account.getId()));

        assertThat(entry.instrumentId()).isEqualTo(instrument.getId());
        assertThat(cashLedger.getEntries(portfolio.getId(), owner.getId(), "BRL"))
                .filteredOn(item -> item.id().equals(entry.id()))
                .singleElement().satisfies(item -> assertThat(item.instrumentId()).isEqualTo(instrument.getId()));
    }

    @Test
    void shouldRejectCashEntryLinkedToAnInstrumentOutsideTheSelectedPortfolio() {
        User owner = users.saveAndFlush(new User("Foreign cash asset owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Foreign cash asset portfolio", "asset membership", null, "BRL", owner));
        FinancialInstitution institution = createInstitution();
        Account account = createAccount(owner, institution, "BRL");
        InvestmentInstrument instrument = instruments.saveAndFlush(new InvestmentInstrument(
                "OUT" + UUID.randomUUID().toString().substring(0, 8),
                "out" + UUID.randomUUID().toString().substring(0, 8),
                "Unheld asset", AssetClass.EQUITY, "BRL", null, "Issuer", "B3", null));

        assertThatThrownBy(() -> cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.INTEREST, LocalDate.of(2026, 12, 28),
                        "BRL", new BigDecimal("2.50"), "Coupon", "Interest received",
                        instrument.getId(), null, account.getId())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must belong to the selected portfolio");
    }

    @Test
    void shouldRejectCashMovementWithoutAnyAccount() {
        User owner = users.saveAndFlush(new User("Missing account owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Missing account portfolio", "account required", null, "BRL", owner));

        assertThatThrownBy(() -> cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.CONTRIBUTION, LocalDate.of(2026, 12, 27),
                        "BRL", new BigDecimal("100.00"), "Portfolio funding", "Bank transfer",
                        null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("At least one source or destination account is required");
    }

    @Test
    void shouldRejectCashAccountWithDifferentCurrency() {
        User owner = users.saveAndFlush(new User("Currency owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Currency portfolio", "currency validation", null, "BRL", owner));
        FinancialInstitution institution = createInstitution();
        Account usdAccount = createAccount(owner, institution, "USD");

        assertThatThrownBy(() -> cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.CONTRIBUTION, LocalDate.of(2026, 12, 27),
                        "BRL", new BigDecimal("100.00"), "Portfolio funding", "Bank transfer",
                        null, usdAccount.getId(), null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Source account currency must match the cash ledger currency");
    }

    private FinancialInstitution createInstitution() {
        return institutions.findByCatalogKey("OTHER")
                .orElseThrow(() -> new AssertionError(
                        "Liquibase must provision the OTHER financial institution"));
    }

    private Account createAccount(User owner, FinancialInstitution institution, String currency) {
        return accounts.saveAndFlush(new Account(
                "ACC-" + UUID.randomUUID(), "Cash account owner",
                BigDecimal.ZERO.setScale(2), owner, institution, currency, AccountType.CHECKING));
    }
}
