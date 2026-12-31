
package com.bracco.ledgerflow.transfer;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.time.LocalDate;
import java.time.Instant;
import java.util.Comparator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import com.bracco.ledgerflow.portfolio.PortfolioCashLedgerService;
import com.bracco.ledgerflow.transfer.PortfolioTransferService;
import com.bracco.ledgerflow.transfer.dto.CreatePortfolioTransferRequest;
import com.bracco.ledgerflow.capital.CapitalFlowService;
import com.bracco.ledgerflow.capital.CapitalFlowType;
import com.bracco.ledgerflow.capital.dto.CreateCapitalFlowRequest;
import com.bracco.ledgerflow.portfolio.PortfolioCashEntryType;
import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.account.AccountType;
import com.bracco.ledgerflow.institution.FinancialInstitution;
import com.bracco.ledgerflow.institution.FinancialInstitutionRepository;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.InstrumentPriceRepository;
import com.bracco.ledgerflow.instrument.InstrumentPriceService;
import com.bracco.ledgerflow.instrument.MarketPriceProjectionService;
import com.bracco.ledgerflow.investment.ShortSellingConfirmationRequiredException;
import com.bracco.ledgerflow.investment.InvestmentTransactionRepository;
import com.bracco.ledgerflow.investment.InvestmentLot;
import com.bracco.ledgerflow.investment.InvestmentLotAllocation;
import com.bracco.ledgerflow.investment.InvestmentLotRepository;
import com.bracco.ledgerflow.investment.InvestmentLotAllocationRepository;
import com.bracco.ledgerflow.investment.InvestmentTransactionResult;
import com.bracco.ledgerflow.investment.InvestmentTransactionService;
import com.bracco.ledgerflow.investment.InvestmentTransactionCorrectionService;
import com.bracco.ledgerflow.investment.DependentInvestmentTransactionsException;
import com.bracco.ledgerflow.investment.LotAllocationMethod;
import com.bracco.ledgerflow.investment.dto.CorrectInvestmentTransactionRequest;
import com.bracco.ledgerflow.investment.dto.CancelInvestmentTransactionRequest;
import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.investment.InvestmentTransactionStatus;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.portfolio.PortfolioService;
import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorRepository;
import com.bracco.ledgerflow.investor.InvestorService;
import com.bracco.ledgerflow.investor.InvestorType;
import com.bracco.ledgerflow.investor.InvestorNotFoundException;
import com.bracco.ledgerflow.portfolio.PortfolioPosition;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import com.bracco.ledgerflow.portfolio.InvestmentPositionProjectionService;
import com.bracco.ledgerflow.outbox.OutboxEvent;
import com.bracco.ledgerflow.outbox.OutboxEventRepository;
import com.bracco.ledgerflow.outbox.ProcessedDomainEventRepository;
import com.bracco.ledgerflow.outbox.ProcessedDomainEventService;
import com.bracco.ledgerflow.transfer.dto.TransferResponse;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;

@Testcontainers
@SpringBootTest
@TestMethodOrder(MethodOrderer.MethodName.class)
class TransferServiceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private TransferService transferService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private FinancialInstitutionRepository institutionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProcessedDomainEventRepository processedDomainEventRepository;

    @Autowired
    private ProcessedDomainEventService processedDomainEventService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PortfolioRepository portfolioRepository;

    @Autowired
    private InvestorRepository investorRepository;

    @Autowired
    private InvestorService investorService;

    @Autowired
    private PortfolioService portfolioService;

    @Autowired
    private InvestmentInstrumentRepository instrumentRepository;

    @Autowired
    private InvestmentTransactionRepository investmentTransactionRepository;

    @Autowired
    private InvestmentLotRepository investmentLotRepository;

    @Autowired
    private InvestmentLotAllocationRepository investmentLotAllocationRepository;

    @Autowired
    private InvestmentTransactionService investmentTransactionService;

    @Autowired
    private InvestmentTransactionCorrectionService investmentTransactionCorrectionService;

    @Autowired
    private PortfolioPositionRepository portfolioPositionRepository;

    @Autowired
    private PortfolioCashLedgerService portfolioCashLedgerService;

    @Autowired
    private PortfolioTransferService portfolioTransferService;

    @Autowired
    private CapitalFlowService capitalFlowService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private InvestmentPositionProjectionService positionProjectionService;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private InstrumentPriceRepository instrumentPriceRepository;

    @Autowired
    private InstrumentPriceService instrumentPriceService;

    @Autowired
    private MarketPriceProjectionService marketPriceProjectionService;

    private User testUser;
    private Account sourceAccount;
    private Account destinationAccount;
    private Portfolio testPortfolio;
    private Investor testInvestor;
    private InvestmentInstrument testInstrument;

    @BeforeEach
    void setUp() {
        // Some cached Spring test contexts reuse this isolated PostgreSQL container without
        // re-running Liquibase. Keep the FIFO baseline marker available for projection tests.
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS public.databasechangelog (
                    id varchar(255), dateexecuted timestamp, orderexecuted integer
                )
                """);
        jdbcTemplate.update("""
                INSERT INTO public.databasechangelog (id, dateexecuted, orderexecuted)
                SELECT '20261227-006-investment-lot-accounting',
                       TIMESTAMP '2026-12-27 00:00:00', 6
                WHERE NOT EXISTS (
                    SELECT 1 FROM public.databasechangelog
                    WHERE id = '20261227-006-investment-lot-accounting'
                )
                """);
        // The integration suite can reuse a PostgreSQL context whose Liquibase history
        // was initialized by a different test configuration. Ensure the audit table exists
        // in that isolated test database before exercising correction/cancellation flows.
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS public.investment_transaction_audit_logs (
                    id uuid PRIMARY KEY,
                    investment_transaction_id uuid NOT NULL
                        REFERENCES public.investment_transactions(id) ON DELETE RESTRICT,
                    revision integer NOT NULL,
                    action varchar(16) NOT NULL
                        CHECK (action IN ('CREATED', 'CORRECTED', 'REPROCESSED', 'VOIDED')),
                    actor varchar(150) NOT NULL,
                    reason varchar(500) NOT NULL,
                    occurred_at timestamptz(6) NOT NULL,
                    before_values jsonb NULL,
                    after_values jsonb NOT NULL,
                    CONSTRAINT uk_investment_transaction_audit_revision
                        UNIQUE (investment_transaction_id, revision)
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_investment_transaction_audit_history
                ON public.investment_transaction_audit_logs
                   (investment_transaction_id, occurred_at DESC)
                """);
        // The shared test container may already have the Liquibase baseline marker while
        // later audit/reprocessing migrations were not applied by this test context.
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS public.investment_transaction_reprocessing_runs (
                    id uuid PRIMARY KEY,
                    investment_transaction_id uuid NOT NULL
                        REFERENCES public.investment_transactions(id) ON DELETE RESTRICT,
                    portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
                    instrument_id uuid NOT NULL REFERENCES public.investment_instruments(id) ON DELETE RESTRICT,
                    transaction_revision integer NOT NULL CHECK (transaction_revision > 1),
                    calculation_revision integer NOT NULL CHECK (calculation_revision > 1),
                    status varchar(16) NOT NULL CHECK (status IN ('COMPLETED', 'FAILED')),
                    from_trade_date date NOT NULL,
                    completed_at timestamptz(6) NOT NULL,
                    inconsistency_report jsonb NOT NULL DEFAULT '[]'::jsonb
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_investment_transaction_reprocessing_history
                ON public.investment_transaction_reprocessing_runs
                   (investment_transaction_id, completed_at DESC)
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS public.instrument_price_audit_logs (
                    id uuid PRIMARY KEY,
                    instrument_price_id uuid NOT NULL
                        REFERENCES public.instrument_prices(id) ON DELETE RESTRICT,
                    action varchar(16) NOT NULL CHECK (action IN ('CREATED', 'CORRECTED', 'VOIDED')),
                    actor varchar(150) NOT NULL,
                    reason varchar(500) NOT NULL,
                    occurred_at timestamptz(6) NOT NULL,
                    previous_price numeric(24, 8),
                    new_price numeric(24, 8),
                    previous_effective_at timestamptz(6),
                    new_effective_at timestamptz(6),
                    related_price_id uuid REFERENCES public.instrument_prices(id) ON DELETE RESTRICT,
                    metadata jsonb
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_price_audit_price_occurred
                ON public.instrument_price_audit_logs (instrument_price_id, occurred_at DESC)
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS public.portfolio_transfer_operations (
                    id uuid PRIMARY KEY,
                    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
                    source_portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
                    destination_portfolio_id uuid NOT NULL REFERENCES public.portfolios(id) ON DELETE RESTRICT,
                    source_cash_entry_id uuid NOT NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
                    destination_cash_entry_id uuid NOT NULL REFERENCES public.portfolio_cash_ledger_entries(id) ON DELETE RESTRICT,
                    effective_date date NOT NULL,
                    currency varchar(3) NOT NULL,
                    amount numeric(24, 2) NOT NULL CHECK (amount > 0),
                    idempotency_key varchar(128) NOT NULL,
                    request_fingerprint varchar(64) NOT NULL,
                    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT ck_portfolio_transfer_distinct_portfolios
                        CHECK (source_portfolio_id <> destination_portfolio_id),
                    CONSTRAINT uk_portfolio_transfer_owner_idempotency
                        UNIQUE (owner_id, idempotency_key)
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_portfolio_transfer_source_date
                ON public.portfolio_transfer_operations(source_portfolio_id, effective_date DESC)
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_portfolio_transfer_destination_date
                ON public.portfolio_transfer_operations(destination_portfolio_id, effective_date DESC)
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS public.capital_flow_events (
                    id uuid PRIMARY KEY,
                    owner_id uuid NOT NULL REFERENCES public.app_users(id) ON DELETE RESTRICT,
                    flow_type varchar(32) NOT NULL CHECK (flow_type IN ('NEW_MONEY', 'DEFINITIVE_EXIT')),
                    effective_date date NOT NULL,
                    currency varchar(3) NOT NULL,
                    amount numeric(24, 2) NOT NULL CHECK (amount > 0),
                    description varchar(500),
                    reason varchar(500) NOT NULL,
                    actor varchar(150) NOT NULL,
                    created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_capital_flow_owner_date
                ON public.capital_flow_events(owner_id, currency, effective_date DESC, created_at DESC)
                """);
        jdbcTemplate.update("DELETE FROM public.portfolio_transfer_operations");
        jdbcTemplate.update("DELETE FROM public.capital_flow_events");
        jdbcTemplate.execute("TRUNCATE TABLE portfolio_transfer_operations, portfolio_cash_ledger_entries, portfolio_cash_snapshots");
        // Audit rows intentionally restrict deletion of their source records in production.
        // Clear these dependent histories explicitly between isolated integration-test cases.
        jdbcTemplate.update("DELETE FROM public.investment_transaction_audit_logs");
        jdbcTemplate.update("DELETE FROM public.instrument_price_audit_logs");
        jdbcTemplate.update("DELETE FROM public.investment_transaction_reprocessing_runs");
        processedDomainEventRepository.deleteAll();
        outboxEventRepository.deleteAll();
        transferRepository.deleteAll();
        investmentLotAllocationRepository.deleteAll();
        investmentLotRepository.deleteAll();
        investmentTransactionRepository.deleteAll();
        portfolioPositionRepository.deleteAll();
        instrumentPriceRepository.deleteAll();
        portfolioRepository.deleteAll();
        investorRepository.deleteAll();
        instrumentRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();

        testUser = userRepository.saveAndFlush(
                new User(
                        "Integration Test User",
                        null
                )
        );

        testInvestor = investorRepository.saveAndFlush(new Investor(
                testUser, InvestorType.INDIVIDUAL, "Integration Test Investor",
                "integration-test-investor", null, null, null));
        testPortfolio = portfolioRepository.saveAndFlush(
                new Portfolio("Integration Portfolio", "integration portfolio", null, "BRL", testUser, testInvestor)
        );

        testInstrument = instrumentRepository.saveAndFlush(
                new InvestmentInstrument(
                        "PETR4", "petr4", "Petrobras PN", AssetClass.EQUITY,
                        "BRL", null, "Petrobras", "B3", null)
        );

        FinancialInstitution otherInstitution = institutionRepository.findByCatalogKey("OTHER")
                .orElseGet(() -> institutionRepository.saveAndFlush(new FinancialInstitution(
                        "OTHER", null, null, "Other", "Other institution", false, "INTERNAL", null)));

        sourceAccount = accountRepository.saveAndFlush(
                new Account(
                        "SRC001",
                        "Source Account",
                        new BigDecimal("1000.00"),
                        testUser,
                        otherInstitution,
                        "BRL",
                        AccountType.CHECKING
                )
        );

        destinationAccount = accountRepository.saveAndFlush(
                new Account(
                        "DST001",
                        "Destination Account",
                        new BigDecimal("500.00"),
                        testUser,
                        institutionRepository.findByCatalogKey("OTHER").orElseThrow(),
                        "BRL",
                        AccountType.CHECKING
                )
        );
    }

    @Test
    void shouldRebuildDailyCashHistoryFromAppendOnlyMovements() {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));
        portfolioCashLedgerService.createEntry(testPortfolio.getId(), testUser.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.CONTRIBUTION, today.minusDays(2), "BRL",
                        new BigDecimal("1000.00000000"), "Opening contribution", "Initial cash funding",
                        null, sourceAccount.getId(), null));
        portfolioCashLedgerService.createEntry(testPortfolio.getId(), testUser.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.FEE, today.minusDays(1), "BRL",
                        new BigDecimal("25.00000000"), "Custody fee", "Broker fee statement",
                        null, sourceAccount.getId(), null));
        portfolioCashLedgerService.createEntry(testPortfolio.getId(), testUser.getId(),
                new CreatePortfolioCashEntryRequest(
                        PortfolioCashEntryType.WITHDRAWAL, today, "BRL",
                        new BigDecimal("100.00000000"), "Cash withdrawal", "Bank transfer",
                        null, null, destinationAccount.getId()));

        var history = portfolioCashLedgerService.getCashHistory(testPortfolio.getId(), testUser.getId(), "BRL");
        assertEquals(3, history.size());
        assertEquals(new BigDecimal("1000.00000000"), history.get(0).closingBalance());
        assertEquals(new BigDecimal("975.00000000"), history.get(1).closingBalance());
        assertEquals(new BigDecimal("875.00000000"), history.get(2).closingBalance());
        var entries = portfolioCashLedgerService.getEntries(testPortfolio.getId(), testUser.getId(), "BRL");
        assertEquals(3, entries.size());
        var withdrawal = entries.stream()
                .filter(entry -> entry.entryType().equals("WITHDRAWAL"))
                .findFirst().orElseThrow();
        var reversal = portfolioCashLedgerService.reverseEntry(
                testPortfolio.getId(), withdrawal.id(), testUser.getId(),
                new com.bracco.ledgerflow.portfolio.dto.ReversePortfolioCashEntryRequest(
                        today, "Withdrawal was entered in error"));
        assertEquals(withdrawal.id(), reversal.reversesEntryId());
        var correctedHistory = portfolioCashLedgerService.getCashHistory(
                testPortfolio.getId(), testUser.getId(), "BRL");
        assertEquals(new BigDecimal("975.00000000"), correctedHistory.get(2).closingBalance());
        assertEquals(4, portfolioCashLedgerService.getEntries(
                testPortfolio.getId(), testUser.getId(), "BRL").size());
    }


    @Test
    void shouldAllowManualCashMovementWithoutBankAccountLinks() {
        var entry = portfolioCashLedgerService.createEntry(testPortfolio.getId(), testUser.getId(),
                new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.DIVIDEND,
                        LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")), "BRL",
                        new BigDecimal("25.00000000"), "Manual cash income", "Broker statement entered manually",
                        null, null, null));
        assertNotNull(entry.id());
        assertEquals(new BigDecimal("25.00000000"), entry.signedAmount());
        assertEquals(null, entry.sourceAccountId());
        assertEquals(null, entry.destinationAccountId());
    }

    @Test
    void shouldReflectBankTransferAsPairedPortfolioCashMovements() {
        transferService.transfer(sourceAccount.getId(), destinationAccount.getId(),
                testPortfolio.getId(), testPortfolio.getId(), new BigDecimal("100.00"),
                testUser, java.util.UUID.randomUUID().toString());
        var entries = portfolioCashLedgerService.getEntries(testPortfolio.getId(), testUser.getId(), "BRL")
                .stream().filter(entry -> "ADJUSTMENT".equals(entry.entryType())).toList();
        assertEquals(2, entries.size());
        assertEquals(0, entries.stream().map(com.bracco.ledgerflow.portfolio.dto.PortfolioCashLedgerEntryResponse::signedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(BigDecimal.ZERO));
        assertTrue(entries.stream().allMatch(entry -> entry.description().startsWith("Bank transfer ")));
    }

    @Test
    void shouldTransferBetweenPortfoliosWithoutBankAccountsAndReplayIdempotently() {
        Portfolio destinationPortfolio = portfolioRepository.saveAndFlush(
                new Portfolio("Destination Portfolio", "internal destination", null, "BRL", testUser, testInvestor));
        portfolioCashLedgerService.createEntry(testPortfolio.getId(), testUser.getId(),
                new CreatePortfolioCashEntryRequest(PortfolioCashEntryType.CONTRIBUTION,
                        LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")), "BRL",
                        new BigDecimal("100.00"), "Opening cash", "Funding for portfolio transfer test"));
        String key = java.util.UUID.randomUUID().toString();
        CreatePortfolioTransferRequest request = new CreatePortfolioTransferRequest(
                testPortfolio.getId(), destinationPortfolio.getId(),
                LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")), "BRL",
                new BigDecimal("75.00"), "Internal allocation", "Move available cash between portfolios");
        var first = portfolioTransferService.transfer(testUser, request, key);
        var replay = portfolioTransferService.transfer(testUser, request, key);
        assertFalse(first.replayed());
        assertTrue(replay.replayed());
        assertEquals(first.id(), replay.id());
        assertEquals(2, portfolioCashLedgerService.getEntries(testPortfolio.getId(), testUser.getId(), "BRL").size());
        assertEquals(1, portfolioCashLedgerService.getEntries(destinationPortfolio.getId(), testUser.getId(), "BRL").size());
        assertEquals(first.sourceCashEntryId(), replay.sourceCashEntryId());
    }

    @Test
    @Transactional
    void shouldRecordOwnerLevelExternalCapitalFlowsWithoutPortfolioOrAccount() {
        var flow = capitalFlowService.create(testUser.getId(),
                new CreateCapitalFlowRequest(CapitalFlowType.NEW_MONEY,
                        LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")), "BRL",
                        new BigDecimal("500.00"), "Initial capital", "External contribution"));
        assertNotNull(flow.id());
        assertEquals("NEW_MONEY", flow.flowType());
        assertEquals(1, capitalFlowService.list(testUser.getId(), "BRL").size());
    }

    @Test
    void shouldTransferMoneySuccessfully() {
        transferService.transfer(
                sourceAccount.getId(),
                destinationAccount.getId(),
                new BigDecimal("100.00"),
                testUser,
                java.util.UUID.randomUUID().toString()
        );

        Account updatedSource = accountRepository
                .findById(sourceAccount.getId())
                .orElseThrow();

        Account updatedDestination = accountRepository
                .findById(destinationAccount.getId())
                .orElseThrow();

        assertEquals(
                0,
                new BigDecimal("900.00").compareTo(updatedSource.getBalance())
        );

        assertEquals(
                0,
                new BigDecimal("600.00").compareTo(updatedDestination.getBalance())
        );

        assertEquals(1, transferRepository.count());
        assertEquals(1, outboxEventRepository.count());

        OutboxEvent event = outboxEventRepository.findAll().get(0);
        assertEquals("account.transfer.completed", event.getEventType());
        assertEquals("Transfer", event.getAggregateType());
        assertTrue(event.getPayload().contains(event.getId().toString()));
        assertTrue(event.getPayload().contains("100.00"));
    }

    @Test
    void shouldRejectTransferWhenBalanceIsInsufficient() {
        assertThrows(
                InsufficientFundsException.class,
                () -> transferService.transfer(
                        sourceAccount.getId(),
                        destinationAccount.getId(),
                        new BigDecimal("2000.00"),
                        testUser,
                        java.util.UUID.randomUUID().toString()
                )
        );

        Account unchangedSource = accountRepository
                .findById(sourceAccount.getId())
                .orElseThrow();

        assertEquals(
                0,
                new BigDecimal("1000.00").compareTo(unchangedSource.getBalance())
        );

        assertEquals(0, transferRepository.count());
        assertEquals(0, outboxEventRepository.count());
    }

    @Test
    void shouldRejectTransferBetweenDifferentCurrencies() {
        Account usdAccount = accountRepository.saveAndFlush(new Account(
                "USD001", "USD Account", new BigDecimal("500.00"), testUser,
                institutionRepository.findByCatalogKey("OTHER").orElseThrow(),
                "USD", AccountType.CHECKING));

        assertThrows(IllegalArgumentException.class, () -> transferService.transfer(
                sourceAccount.getId(), usdAccount.getId(), new BigDecimal("10.00"),
                testUser, java.util.UUID.randomUUID().toString()));
        assertEquals(new BigDecimal("1000.00"), accountRepository.findById(sourceAccount.getId()).orElseThrow().getBalance());
        assertEquals(0, transferRepository.count());
    }

    @Test
    void shouldRecordKafkaEventOnlyOnceWhenDeliveryIsRepeated() {
        var eventId = java.util.UUID.randomUUID();
        String payload = "{\"eventId\":\"" + eventId
                + "\",\"eventType\":\"account.transfer.completed\",\"aggregateId\":\"transfer-1\"}";

        assertTrue(processedDomainEventService.recordIfNew(
                eventId, "account.transfer.completed", "transfer-1", payload));
        assertFalse(processedDomainEventService.recordIfNew(
                eventId, "account.transfer.completed", "transfer-1", payload));
        assertThrows(IllegalStateException.class, () -> processedDomainEventService.recordIfNew(
                eventId, "account.transfer.completed", "transfer-1", payload + " "));
        assertEquals(1, processedDomainEventRepository.count());
    }

    @Test
    void shouldRejectTransferBetweenSameAccount() {
        assertThrows(
                IllegalArgumentException.class,
                () -> transferService.transfer(
                        sourceAccount.getId(),
                        sourceAccount.getId(),
                        new BigDecimal("100.00"),
                        testUser,
                        java.util.UUID.randomUUID().toString()
                )
        );

        assertEquals(0, transferRepository.count());
    }

    @Test
    void shouldReturnTransfersWithAccountDetails() {
        transferService.transfer(
                sourceAccount.getId(),
                destinationAccount.getId(),
                new BigDecimal("100.00"),
                testUser,
                        java.util.UUID.randomUUID().toString()
        );

        Page<TransferResponse> result = transferService.getTransfers(
                testUser,
                PageRequest.of(0, 10)
        );

        assertEquals(1, result.getTotalElements());
        assertEquals(1, result.getContent().size());

        TransferResponse response = result.getContent().get(0);

        assertEquals(sourceAccount.getId(), response.sourceAccountId());
        assertEquals("SRC001", response.sourceAccountNumber());
        assertEquals("Source Account", response.sourceAccountHolder());

        assertEquals(destinationAccount.getId(), response.destinationAccountId());
        assertEquals("DST001", response.destinationAccountNumber());
        assertEquals("Destination Account", response.destinationAccountHolder());

        assertEquals(
                0,
                new BigDecimal("100.00").compareTo(response.amount())
        );

        assertNotNull(response.createdAt());
    }

    @Test
    void shouldPaginateTransfers() {
        transferService.transfer(
                sourceAccount.getId(),
                destinationAccount.getId(),
                new BigDecimal("100.00"),
                testUser,
                        java.util.UUID.randomUUID().toString()
        );

        transferService.transfer(
                sourceAccount.getId(),
                destinationAccount.getId(),
                new BigDecimal("50.00"),
                testUser,
                        java.util.UUID.randomUUID().toString()
        );

        Page<TransferResponse> firstPage = transferService.getTransfers(
                testUser,
                PageRequest.of(0, 1)
        );

        Page<TransferResponse> secondPage = transferService.getTransfers(
                testUser,
                PageRequest.of(1, 1)
        );

        assertEquals(2, firstPage.getTotalElements());
        assertEquals(2, firstPage.getTotalPages());

        assertEquals(1, firstPage.getContent().size());
        assertEquals(1, secondPage.getContent().size());

        assertNotEquals(
                firstPage.getContent().get(0).id(),
                secondPage.getContent().get(0).id()
        );
    }

    @Test
    void shouldReturnOriginalTransferWithoutDebitingTwiceWhenRequestIsRetried() {
        String key = java.util.UUID.randomUUID().toString();

        TransferResult first = transferService.transfer(
                sourceAccount.getId(), destinationAccount.getId(),
                new BigDecimal("100.00"), testUser, key);
        TransferResult retry = transferService.transfer(
                sourceAccount.getId(), destinationAccount.getId(),
                new BigDecimal("100.00"), testUser, key);

        assertEquals(false, first.replayed());
        assertEquals(true, retry.replayed());
        assertEquals(first.transfer().getId(), retry.transfer().getId());
        assertEquals(1, transferRepository.count());
        assertEquals(1, outboxEventRepository.count());
        assertEquals(0, new BigDecimal("900.00").compareTo(
                accountRepository.findById(sourceAccount.getId()).orElseThrow().getBalance()));
        assertEquals(0, new BigDecimal("600.00").compareTo(
                accountRepository.findById(destinationAccount.getId()).orElseThrow().getBalance()));
    }

    @Test
    void shouldRejectReusingIdempotencyKeyWithDifferentPayload() {
        String key = java.util.UUID.randomUUID().toString();
        transferService.transfer(sourceAccount.getId(), destinationAccount.getId(),
                new BigDecimal("100.00"), testUser, key);

        assertThrows(IdempotencyConflictException.class, () ->
                transferService.transfer(sourceAccount.getId(), destinationAccount.getId(),
                        new BigDecimal("150.00"), testUser, key));

        assertEquals(1, transferRepository.count());
        assertEquals(0, new BigDecimal("900.00").compareTo(
                accountRepository.findById(sourceAccount.getId()).orElseThrow().getBalance()));
    }


    @Test
    void shouldProcessConcurrentRequestsWithSameKeyOnlyOnce() throws Exception {
        String key = java.util.UUID.randomUUID().toString();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            var request = (java.util.concurrent.Callable<TransferResult>) () -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to start concurrent requests");
                }
                return transferService.transfer(
                        sourceAccount.getId(), destinationAccount.getId(),
                        new BigDecimal("100.00"), testUser, key);
            };

            Future<TransferResult> firstFuture = executor.submit(request);
            Future<TransferResult> secondFuture = executor.submit(request);

            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both requests should be ready");
            start.countDown();

            TransferResult first = firstFuture.get(10, TimeUnit.SECONDS);
            TransferResult second = secondFuture.get(10, TimeUnit.SECONDS);

            assertEquals(first.transfer().getId(), second.transfer().getId());
            assertEquals(1, (int) (first.replayed() ? 0 : 1) + (second.replayed() ? 0 : 1));
            assertEquals(1, transferRepository.count());
            assertEquals(0, new BigDecimal("900.00").compareTo(
                    accountRepository.findById(sourceAccount.getId()).orElseThrow().getBalance()));
            assertEquals(0, new BigDecimal("600.00").compareTo(
                    accountRepository.findById(destinationAccount.getId()).orElseThrow().getBalance()));
        } finally {
            executor.shutdownNow();
        }
    }


    @Test
    void shouldAssociatePortfolioWithOwnedInvestor() {
        Investor investor = investorService.create(
                InvestorType.INDIVIDUAL,
                "Jane Investor",
                "529.982.247-25",
                "jane@example.com",
                null,
                testUser
        );

        Portfolio portfolio = portfolioService.create(
                "Jane Retirement",
                "Long-term retirement portfolio",
                "BRL",
                investor.getId(),
                testUser
        );

        assertEquals(investor.getId(), portfolio.getInvestor().getId());
        assertEquals("Jane Investor", portfolio.getInvestor().getName());
        assertEquals(investor.getId(), portfolioService.getById(portfolio.getId(), testUser.getId())
                .getInvestor().getId());
    }

    @Test
    void shouldPreventAssigningAnotherUsersInvestorToPortfolio() {
        Investor investor = investorService.create(
                InvestorType.INDIVIDUAL,
                "Jane Investor",
                "529.982.247-25",
                null,
                null,
                testUser
        );
        User anotherUser = userRepository.saveAndFlush(new User("Another Owner", null));

        assertThrows(InvestorNotFoundException.class, () ->
                portfolioService.create(
                        "Unauthorized Portfolio", null, "BRL", investor.getId(), anotherUser));
    }

    @Test
    void shouldPersistInvestmentBuyAndItsOutboxEventAtomically() {
        InvestmentTransactionResult result = createInvestmentTrade(
                InvestmentTransactionSide.BUY, "10", "20.50", "investment-buy-001");

        assertFalse(result.replayed());
        assertEquals(1, investmentTransactionRepository.count());
        assertEquals(1, outboxEventRepository.count());

        OutboxEvent event = outboxEventRepository.findAll().get(0);
        assertEquals("investment.transaction.created", event.getEventType());
        assertEquals("Portfolio", event.getAggregateType());
        assertEquals(testPortfolio.getId().toString(), event.getAggregateId());
        assertTrue(event.getPayload().contains("PETR4"));
        assertTrue(event.getPayload().contains("205.00000000"));
    }

    @Test
    void shouldRejectSaleWhenThereIsNoAvailablePosition() {
        assertThrows(ShortSellingConfirmationRequiredException.class, () ->
                createInvestmentTrade(InvestmentTransactionSide.SELL, "1", "20.00", "investment-sell-001"));

        assertEquals(0, investmentTransactionRepository.count());
        assertEquals(0, outboxEventRepository.count());
    }

    @Test
    void shouldCalculateNetPositionFromConfirmedInvestmentTransactions() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "investment-buy-002");
        createInvestmentTrade(InvestmentTransactionSide.SELL, "4", "22.00", "investment-sell-002");

        BigDecimal netQuantity = investmentTransactionRepository.calculateNetQuantity(
                testPortfolio.getId(),
                testInstrument.getId(),
                InvestmentTransactionStatus.CONFIRMED,
                InvestmentTransactionSide.BUY
        );

        assertEquals(0, new BigDecimal("6.00000000").compareTo(netQuantity));
        assertEquals(2, investmentTransactionRepository.count());
        assertEquals(2, outboxEventRepository.count());
    }

    @Test
    void shouldReplayInvestmentTransactionWithoutPublishingDuplicateEvent() {
        InvestmentTransactionResult first = createInvestmentTrade(
                InvestmentTransactionSide.BUY, "5", "18.00", "investment-replay");
        InvestmentTransactionResult retry = createInvestmentTrade(
                InvestmentTransactionSide.BUY, "5", "18.00", "investment-replay");

        assertFalse(first.replayed());
        assertTrue(retry.replayed());
        assertEquals(first.transaction().getId(), retry.transaction().getId());
        assertEquals(1, investmentTransactionRepository.count());
        assertEquals(1, outboxEventRepository.count());
    }

    @Test
    void shouldRejectReusingInvestmentIdempotencyKeyWithDifferentPayload() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "5", "18.00", "investment-conflict");

        assertThrows(IdempotencyConflictException.class, () ->
                createInvestmentTrade(InvestmentTransactionSide.BUY, "6", "18.00", "investment-conflict"));

        assertEquals(1, investmentTransactionRepository.count());
        assertEquals(1, outboxEventRepository.count());
    }


    @Test
    void shouldProcessConcurrentInvestmentRequestsWithSameKeyOnlyOnce() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            var request = (java.util.concurrent.Callable<InvestmentTransactionResult>) () -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to start concurrent investment requests");
                }
                return createInvestmentTrade(
                        InvestmentTransactionSide.BUY, "10", "20.00", "investment-concurrent-key");
            };

            Future<InvestmentTransactionResult> firstFuture = executor.submit(request);
            Future<InvestmentTransactionResult> secondFuture = executor.submit(request);

            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both investment requests should be ready");
            start.countDown();

            InvestmentTransactionResult first = firstFuture.get(10, TimeUnit.SECONDS);
            InvestmentTransactionResult second = secondFuture.get(10, TimeUnit.SECONDS);

            assertEquals(first.transaction().getId(), second.transaction().getId());
            assertEquals(1, (int) (first.replayed() ? 0 : 1) + (second.replayed() ? 0 : 1));
            assertEquals(1, investmentTransactionRepository.count());
            assertEquals(1, outboxEventRepository.count());
        } finally {
            executor.shutdownNow();
        }
    }


    @Test
    void shouldApplyInvestmentEventOnceAndDeduplicateRedelivery() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "position-buy-001");
        OutboxEvent event = outboxEventRepository.findAll().get(0);

        assertTrue(processOutboxEvent(event));
        assertFalse(processOutboxEvent(event));

        var positions = positionProjectionService.getPositions(testPortfolio.getId(), testUser.getId());
        assertEquals(1, positions.size());
        assertEquals(new BigDecimal("10.00000000"), positions.get(0).getQuantity());
        assertEquals(new BigDecimal("20.00000000"), positions.get(0).getAverageCost());
        assertEquals(new BigDecimal("200.00000000"), positions.get(0).getCostBasis());
        assertEquals(1, processedDomainEventRepository.count());
    }

    @Test
    void shouldUpdatePositionAndRealizedPnlFromOrderedInvestmentEvents() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "position-buy-002");
        createInvestmentTrade(InvestmentTransactionSide.SELL, "4", "22.00", "position-sell-002");

        outboxEventRepository.findAll().stream()
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        var positions = positionProjectionService.getPositions(testPortfolio.getId(), testUser.getId());
        assertEquals(1, positions.size());
        PortfolioPosition position = positions.get(0);
        assertEquals(new BigDecimal("6.00000000"), position.getQuantity());
        assertEquals(new BigDecimal("20.00000000"), position.getAverageCost());
        assertEquals(new BigDecimal("120.00000000"), position.getCostBasis());
        assertEquals(new BigDecimal("8.00000000"), position.getRealizedPnl());
        assertEquals(2, processedDomainEventRepository.count());
    }

    @Test
    void zzzzShouldRebuildRealizedPnlUsingAuditedValuesForSaleCorrectionAndCancellation() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "pnl-rebuild-buy");
        InvestmentTransactionResult firstSale = createInvestmentTrade(
                InvestmentTransactionSide.SELL, "4", "22.00", "pnl-rebuild-first-sale");
        InvestmentTransactionResult secondSale = createInvestmentTrade(
                InvestmentTransactionSide.SELL, "2", "24.00", "pnl-rebuild-second-sale");

        outboxEventRepository.findAll().stream()
                .filter(event -> "investment.transaction.created".equals(event.getEventType()))
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        PortfolioPosition before = positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0);
        assertEquals(new BigDecimal("4.00000000"), before.getQuantity());
        assertEquals(new BigDecimal("16.00000000"), before.getRealizedPnl());

        investmentTransactionCorrectionService.correct(
                firstSale.transaction().getId(), testUser.getId(),
                new CorrectInvestmentTransactionRequest(
                        1, InvestmentTransactionSide.SELL,
                        new BigDecimal("3.00000000"), new BigDecimal("25.00000000"),
                        BigDecimal.ZERO, LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 29),
                        LotAllocationMethod.FIFO, "Corrected sale quantity and price", null, null, null, null, false));

        PortfolioPosition afterCorrection = positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0);
        assertEquals(new BigDecimal("5.00000000"), afterCorrection.getQuantity());
        assertEquals(new BigDecimal("23.00000000"), afterCorrection.getRealizedPnl());

        investmentTransactionCorrectionService.cancel(
                secondSale.transaction().getId(), testUser.getId(),
                new CancelInvestmentTransactionRequest(1, "Sale was entered by mistake"));

        PortfolioPosition afterCancellation = positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0);
        assertEquals(new BigDecimal("7.00000000"), afterCancellation.getQuantity());
        assertEquals(new BigDecimal("15.00000000"), afterCancellation.getRealizedPnl());
    }

    @Test
    void zzzzzShouldRequireAndThenCascadeCancelLaterOperationsForCorrectionsAndNewTrades() {
        InvestmentTransactionResult originalBuy = createInvestmentTradeAtDate(
                InvestmentTransactionSide.BUY, "10", "20.00", "cascade-original-buy",
                LocalDate.of(2026, 12, 25));
        InvestmentTransactionResult laterSale = createInvestmentTradeAtDate(
                InvestmentTransactionSide.SELL, "4", "22.00", "cascade-later-sale",
                LocalDate.of(2026, 12, 27));
        outboxEventRepository.findAll().stream()
                .filter(event -> "investment.transaction.created".equals(event.getEventType()))
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        CorrectInvestmentTransactionRequest correction = new CorrectInvestmentTransactionRequest(
                1, InvestmentTransactionSide.BUY, new BigDecimal("11.00000000"),
                new BigDecimal("20.00000000"), BigDecimal.ZERO,
                LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 29),
                null, "Corrected purchase quantity", null, null, null, null, false);
        DependentInvestmentTransactionsException dependency = assertThrows(
                DependentInvestmentTransactionsException.class,
                () -> investmentTransactionCorrectionService.correct(
                        originalBuy.transaction().getId(), testUser.getId(), correction));
        assertEquals(1, dependency.getDependentTransactions().size());

        investmentTransactionCorrectionService.correct(
                originalBuy.transaction().getId(), testUser.getId(), correction,
                true, "User authorized cancellation of later dependent operations");

        assertEquals(InvestmentTransactionStatus.CANCELLED,
                investmentTransactionRepository.findById(laterSale.transaction().getId()).orElseThrow().getStatus());
        assertEquals(new BigDecimal("11.00000000"),
                investmentTransactionRepository.findById(originalBuy.transaction().getId()).orElseThrow().getQuantity());
        assertEquals(new BigDecimal("11.00000000"), positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0).getQuantity());
    }

    @Test
    void zzzzzzShouldRequireAndThenCascadeCancelLaterOperationsWhenCreatingRetroactiveTrade() {
        InvestmentTransactionResult originalBuy = createInvestmentTradeAtDate(
                InvestmentTransactionSide.BUY, "10", "20.00", "cascade-create-original-buy",
                LocalDate.of(2026, 12, 25));
        InvestmentTransactionResult laterSale = createInvestmentTradeAtDate(
                InvestmentTransactionSide.SELL, "4", "22.00", "cascade-create-later-sale",
                LocalDate.of(2026, 12, 28));
        outboxEventRepository.findAll().stream()
                .filter(event -> "investment.transaction.created".equals(event.getEventType()))
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        assertThrows(DependentInvestmentTransactionsException.class, () ->
                investmentTransactionService.create(
                        testPortfolio.getId(), testInstrument.getId(), InvestmentTransactionSide.BUY,
                        new BigDecimal("5.00000000"), new BigDecimal("21.00000000"), BigDecimal.ZERO,
                        LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 29),
                        testUser, "cascade-create-retroactive"));

        InvestmentTransactionResult retroactive = investmentTransactionService.create(
                testPortfolio.getId(), testInstrument.getId(), InvestmentTransactionSide.BUY,
                new BigDecimal("5.00000000"), new BigDecimal("21.00000000"), BigDecimal.ZERO,
                LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 29),
                testUser, "cascade-create-retroactive-confirmed", null, null, null,
                true, "User authorized cancellation before retroactive operation creation");
        outboxEventRepository.findAll().stream()
                .filter(event -> "investment.transaction.created".equals(event.getEventType()))
                .filter(event -> event.getPayload().contains(retroactive.transaction().getId().toString()))
                .forEach(this::processOutboxEvent);

        assertEquals(InvestmentTransactionStatus.CANCELLED,
                investmentTransactionRepository.findById(laterSale.transaction().getId()).orElseThrow().getStatus());
        assertEquals(InvestmentTransactionStatus.CONFIRMED, retroactive.transaction().getStatus());
        assertEquals(new BigDecimal("15.00000000"), positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0).getQuantity());
    }

    @Test
    void shouldRollbackInboxClaimWhenPositionProjectionFails() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "position-rollback");
        OutboxEvent event = outboxEventRepository.findAll().get(0);
        JsonNode malformedEvent = jsonMapper.readTree(
                "{\"eventId\":\"" + event.getId() + "\",\"data\":{}}");

        assertThrows(IllegalArgumentException.class, () ->
                processedDomainEventService.processIfNew(
                        event.getId(),
                        event.getEventType(),
                        event.getAggregateId(),
                        event.getPayload(),
                        () -> positionProjectionService.applyInvestmentTransactionCreated(malformedEvent)
                ));

        assertEquals(0, processedDomainEventRepository.count());
        assertEquals(0, portfolioPositionRepository.count());
    }


    @Test
    void shouldApplyMarketPriceAndCalculateUnrealizedPnl() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "valuation-buy-001");
        createMarketPrice("25.00", "MANUAL", Instant.parse("2026-12-26T15:00:00Z"));

        outboxEventRepository.findAll().stream()
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        PortfolioPosition position = positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0);
        assertEquals(new BigDecimal("25.00000000"), position.getMarketPrice());
        assertEquals(new BigDecimal("250.00000000"), position.getMarketValue());
        assertEquals(new BigDecimal("50.00000000"), position.getUnrealizedPnl());
        assertEquals(Instant.parse("2026-12-26T15:00:00Z"), position.getPriceAt());
    }

    @Test
    void shouldIgnoreStaleMarketPriceEvents() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "valuation-buy-002");
        createMarketPrice("25.00", "MANUAL", Instant.parse("2026-12-26T15:00:00Z"));
        createMarketPrice("24.00", "MANUAL", Instant.parse("2026-12-25T14:00:00Z"));

        outboxEventRepository.findAll().stream()
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        PortfolioPosition position = positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0);
        assertEquals(new BigDecimal("25.00000000"), position.getMarketPrice());
        assertEquals(Instant.parse("2026-12-26T15:00:00Z"), position.getPriceAt());
    }

    @Test
    void shouldInitializeNewPositionWithLatestPriceWhenPriceEventWasPublishedFirst() {
        createMarketPrice("25.00", "MANUAL", Instant.parse("2026-12-26T15:00:00Z"));
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "valuation-buy-003");

        outboxEventRepository.findAll().stream()
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        PortfolioPosition position = positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0);
        assertEquals(new BigDecimal("25.00000000"), position.getMarketPrice());
        assertEquals(new BigDecimal("250.00000000"), position.getMarketValue());
    }


    @Test
    void shouldRecalculateMarketValueAfterAdditionalInvestmentTrade() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "20.00", "valuation-first-buy");
        createMarketPrice("25.00", "MANUAL", Instant.parse("2026-12-26T15:00:00Z"));
        outboxEventRepository.findAll().stream()
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        createInvestmentTrade(InvestmentTransactionSide.BUY, "5", "22.00", "valuation-second-buy");
        OutboxEvent latestTransactionEvent = outboxEventRepository.findAll().stream()
                .filter(event -> "investment.transaction.created".equals(event.getEventType()))
                .max(Comparator.comparing(OutboxEvent::getOccurredAt))
                .orElseThrow();
        processOutboxEvent(latestTransactionEvent);

        PortfolioPosition position = positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0);
        assertEquals(new BigDecimal("15.00000000"), position.getQuantity());
        assertEquals(new BigDecimal("310.00000000"), position.getCostBasis());
        assertEquals(new BigDecimal("375.00000000"), position.getMarketValue());
        assertEquals(new BigDecimal("65.00000000"), position.getUnrealizedPnl());
    }

    private void createMarketPrice(String price, String source, Instant effectiveAt) {
        instrumentPriceService.create(
                testInstrument.getId(),
                new BigDecimal(price),
                "BRL",
                source,
                effectiveAt
        );
    }

    private boolean processOutboxEvent(OutboxEvent event) {
        JsonNode payload = jsonMapper.readTree(event.getPayload());
        return processedDomainEventService.processIfNew(
                event.getId(),
                event.getEventType(),
                event.getAggregateId(),
                event.getPayload(),
                () -> {
                    if ("investment.transaction.created".equals(event.getEventType())) {
                        positionProjectionService.applyInvestmentTransactionCreated(payload);
                    } else if ("market.price.updated".equals(event.getEventType())) {
                        marketPriceProjectionService.applyMarketPriceUpdated(payload);
                    }
                }
        );
    }

    private InvestmentTransactionResult createInvestmentTradeAtDate(
            InvestmentTransactionSide side, String quantity, String unitPrice, String idempotencyKey,
            LocalDate tradeDate) {
        return investmentTransactionService.create(
                testPortfolio.getId(), testInstrument.getId(), side,
                new BigDecimal(quantity), new BigDecimal(unitPrice), BigDecimal.ZERO,
                tradeDate, tradeDate.plusDays(2), testUser, idempotencyKey);
    }

    private InvestmentTransactionResult createInvestmentTrade(
            InvestmentTransactionSide side, String quantity, String unitPrice, String idempotencyKey) {
        return investmentTransactionService.create(
                testPortfolio.getId(),
                testInstrument.getId(),
                side,
                new BigDecimal(quantity),
                new BigDecimal(unitPrice),
                BigDecimal.ZERO,
                LocalDate.of(2026, 12, 26),
                LocalDate.of(2026, 12, 29),
                testUser,
                idempotencyKey
        );
    }

    @Test
    void shouldAllocateSaleAcrossPurchaseLotsUsingFifoAndPersistHistory() {
        createInvestmentTrade(InvestmentTransactionSide.BUY, "5", "10.00", "fifo-buy-oldest");
        createInvestmentTrade(InvestmentTransactionSide.BUY, "10", "12.00", "fifo-buy-next");
        createInvestmentTrade(InvestmentTransactionSide.SELL, "8", "13.00", "fifo-sell");

        outboxEventRepository.findAll().stream()
                .filter(event -> "investment.transaction.created".equals(event.getEventType()))
                .sorted(Comparator.comparing(OutboxEvent::getOccurredAt))
                .forEach(this::processOutboxEvent);

        PortfolioPosition position = positionProjectionService
                .getPositions(testPortfolio.getId(), testUser.getId()).get(0);
        assertEquals(new BigDecimal("7.00000000"), position.getQuantity());
        assertEquals(new BigDecimal("84.00000000"), position.getCostBasis());
        assertEquals(new BigDecimal("12.00000000"), position.getAverageCost());
        assertEquals(new BigDecimal("18.00000000"), position.getRealizedPnl());

        var lots = investmentLotRepository.findAll().stream()
                .sorted(Comparator.comparing(InvestmentLot::getAcquisitionUnitPrice))
                .toList();
        assertEquals(2, lots.size());
        assertEquals(new BigDecimal("0E-8"), lots.get(0).getQuantityRemaining());
        assertEquals(new BigDecimal("7.00000000"), lots.get(1).getQuantityRemaining());
        assertEquals(new BigDecimal("84.00000000"), lots.get(1).getRemainingCostBasis());

        var allocations = investmentLotAllocationRepository.findAll().stream()
                .sorted(Comparator.comparing(InvestmentLotAllocation::getQuantity))
                .toList();
        assertEquals(2, allocations.size());
        assertEquals(new BigDecimal("3.00000000"), allocations.get(0).getQuantity());
        assertEquals(new BigDecimal("36.00000000"), allocations.get(0).getAllocatedCostBasis());
        assertEquals(new BigDecimal("5.00000000"), allocations.get(1).getQuantity());
        assertEquals(new BigDecimal("50.00000000"), allocations.get(1).getAllocatedCostBasis());
        assertTrue(allocations.stream().allMatch(
                allocation -> allocation.getAllocationMethod()
                        == com.bracco.ledgerflow.investment.LotAllocationMethod.FIFO));
    }

}
