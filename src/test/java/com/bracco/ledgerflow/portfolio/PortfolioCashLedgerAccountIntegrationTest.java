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
import com.bracco.ledgerflow.investment.InvestmentLotCouponScheduleService;
import com.bracco.ledgerflow.investment.dto.UpdateInvestmentLotCouponRequest;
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
    @Autowired InvestmentLotCouponScheduleService couponSchedules;
    @Autowired InvestmentPositionProjectionService projections;
    @Autowired JsonMapper jsonMapper;

    @Test
    void shouldReturnAllCashLedgerEntriesBeyondThePrevious250EntryLimit() {
        User owner = users.saveAndFlush(new User("Complete cash history owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Complete cash history portfolio", "unlimited cash history", null, "BRL", owner));
        Instant createdAt = Instant.now();
        for (int index = 0; index < 260; index++) {
            jdbcTemplate.update("""
                    INSERT INTO public.portfolio_cash_ledger_entries (
                        id, owner_id, portfolio_id, currency, entry_type, effective_date,
                        signed_amount, description, actor, reason, created_at
                    )
                    VALUES (?, ?, ?, 'BRL', 'CONTRIBUTION', DATE '2026-12-01', 1,
                            ?, ?, 'Pagination regression test', ?)
                    """,
                    UUID.randomUUID(), owner.getId(), portfolio.getId(),
                    "Cash entry " + index, owner.getId().toString(),
                    java.sql.Timestamp.from(createdAt.plusNanos(index)));
        }

        assertThat(cashLedger.getEntries(portfolio.getId(), owner.getId(), "BRL"))
                .hasSize(260);
    }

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
    void shouldGenerateAndEditPerCouponAmortizationInstructions() {
        User owner = users.saveAndFlush(new User("Coupon schedule owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Coupon schedule portfolio", "fixed income coupons", null, "BRL", owner));
        FinancialInstitution institution = createInstitution();
        Account account = createAccount(owner, institution, "BRL");
        InvestmentInstrument instrument = instruments.saveAndFlush(new InvestmentInstrument(
                "FIX" + UUID.randomUUID().toString().substring(0, 8),
                "fix" + UUID.randomUUID().toString().substring(0, 8),
                "Fixed income coupon test", AssetClass.FIXED_INCOME,
                "BRL", null, "Issuer", null, null));
        InvestmentTransaction purchase = transactions.saveAndFlush(new InvestmentTransaction(
                owner, portfolio, instrument, account, InvestmentTransactionSide.BUY,
                new BigDecimal("10.00000000"), new BigDecimal("100.00000000"),
                BigDecimal.ZERO.setScale(8), new BigDecimal("1000.00000000"),
                new BigDecimal("1000.00000000"), "BRL",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2),
                "coupon-schedule-" + UUID.randomUUID(), "coupon-schedule-fingerprint"));
        InvestmentLot lot = new InvestmentLot(purchase);
        lot.updateContractTerms("PREFIXED", null, null,
                LocalDate.of(2025, 12, 1), LocalDate.of(2026, 1, 1),
                LocalDate.of(2027, 1, 1), 2, new BigDecimal("12.5"),
                "CALENDAR_DAYS", "LINEAR", "ACT_365", "PERIODIC_INTEREST");
        lots.saveAndFlush(lot);

        var generated = couponSchedules.generate(portfolio.getId(), lot.getId(), owner);
        assertThat(generated).hasSize(2);
        assertThat(generated.get(0).paymentDate()).isEqualTo(LocalDate.of(2026, 7, 1));
        assertThat(generated.get(1).paymentDate()).isEqualTo(LocalDate.of(2027, 1, 1));

        var updated = couponSchedules.update(portfolio.getId(), lot.getId(), generated.get(0).id(), owner,
                new UpdateInvestmentLotCouponRequest(
                        LocalDate.of(2026, 7, 2), new BigDecimal("10.000000"),
                        "ISSUE_VALUE", true));

        assertThat(updated.amortizationPercent()).isEqualByComparingTo("10");
        assertThat(updated.amortizationBasis()).isEqualTo("ISSUE_VALUE");
        assertThat(updated.interestReincorporated()).isTrue();
    }

    @Test
    void shouldAllowManualCashMovementWithoutAnyBankAccount() {
        User owner = users.saveAndFlush(new User("Manual cash owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Manual cash portfolio", "manual entry without bank account", null, "BRL", owner));

        var entry = cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.CONTRIBUTION, LocalDate.of(2026, 12, 27),
                        "BRL", new BigDecimal("100.00"), "Manual portfolio funding", "User-entered provision",
                        null, null, null));

        assertThat(entry.signedAmount()).isEqualByComparingTo("100.00000000");
        assertThat(entry.sourceAccountId()).isNull();
        assertThat(entry.destinationAccountId()).isNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM portfolio_cash_ledger_entries WHERE id = ?",
                Integer.class, entry.id())).isEqualTo(1);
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

    @Test
    void shouldRebuildMultiYearCashHistoryWithCorrectOpeningAndClosingBalances() {
        User owner = users.saveAndFlush(new User("Historical cash owner", null));
        Portfolio portfolio = portfolios.saveAndFlush(
                new Portfolio("Historical cash portfolio", "snapshot rebuild", null, "BRL", owner));
        FinancialInstitution institution = createInstitution();
        Account account = createAccount(owner, institution, "BRL");

        cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.CONTRIBUTION, LocalDate.of(2023, 1, 2),
                        "BRL", new BigDecimal("100.00"), "Opening funding", "Historical test",
                        null, account.getId(), null));
        cashLedger.createEntry(portfolio.getId(), owner.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.WITHDRAWAL, LocalDate.of(2023, 1, 3),
                        "BRL", new BigDecimal("25.00"), "Withdrawal", "Historical test",
                        null, null, account.getId()));

        var history = cashLedger.getCashHistory(portfolio.getId(), owner.getId(), "BRL");

        assertThat(history).hasSize((int) (LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"))
                .toEpochDay() - LocalDate.of(2023, 1, 2).toEpochDay() + 1));
        assertThat(history.get(0).referenceDate()).isEqualTo(LocalDate.of(2023, 1, 2));
        assertThat(history.get(0).openingBalance()).isEqualByComparingTo("0.00000000");
        assertThat(history.get(0).inflows()).isEqualByComparingTo("100.00000000");
        assertThat(history.get(0).closingBalance()).isEqualByComparingTo("100.00000000");
        assertThat(history.get(1).referenceDate()).isEqualTo(LocalDate.of(2023, 1, 3));
        assertThat(history.get(1).openingBalance()).isEqualByComparingTo("100.00000000");
        assertThat(history.get(1).outflows()).isEqualByComparingTo("25.00000000");
        assertThat(history.get(1).closingBalance()).isEqualByComparingTo("75.00000000");
        assertThat(history.get(2).openingBalance()).isEqualByComparingTo("75.00000000");
        assertThat(history.get(2).closingBalance()).isEqualByComparingTo("75.00000000");
        assertThat(history.get(history.size() - 1).referenceDate())
                .isEqualTo(LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")));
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
