package com.bracco.ledgerflow.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.account.AccountType;
import com.bracco.ledgerflow.institution.FinancialInstitution;
import com.bracco.ledgerflow.institution.FinancialInstitutionRepository;
import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(properties = {"app.kafka.enabled=false", "app.outbox.publisher.enabled=false"})
@Transactional
class PortfolioCashLedgerAccountIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired UserRepository users;
    @Autowired PortfolioRepository portfolios;
    @Autowired AccountRepository accounts;
    @Autowired FinancialInstitutionRepository institutions;
    @Autowired PortfolioCashLedgerService cashLedger;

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
        return institutions.findByCatalogKey("OTHER").orElseThrow();
    }

    private Account createAccount(User owner, FinancialInstitution institution, String currency) {
        return accounts.saveAndFlush(new Account(
                "ACC-" + UUID.randomUUID(), "Cash account owner",
                BigDecimal.ZERO.setScale(2), owner, institution, currency, AccountType.CHECKING));
    }
}
