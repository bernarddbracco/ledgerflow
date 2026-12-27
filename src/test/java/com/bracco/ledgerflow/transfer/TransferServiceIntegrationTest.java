
package com.bracco.ledgerflow.transfer;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.bracco.ledgerflow.account.Account;
import com.bracco.ledgerflow.account.AccountRepository;
import com.bracco.ledgerflow.outbox.OutboxEvent;
import com.bracco.ledgerflow.outbox.OutboxEventRepository;
import com.bracco.ledgerflow.outbox.ProcessedDomainEventRepository;
import com.bracco.ledgerflow.outbox.ProcessedDomainEventService;
import com.bracco.ledgerflow.transfer.dto.TransferResponse;
import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.user.UserRepository;

@Testcontainers
@SpringBootTest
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
    private TransferRepository transferRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProcessedDomainEventRepository processedDomainEventRepository;

    @Autowired
    private ProcessedDomainEventService processedDomainEventService;

    @Autowired
    private UserRepository userRepository;

    private User testUser;
    private Account sourceAccount;
    private Account destinationAccount;

    @BeforeEach
    void setUp() {
        processedDomainEventRepository.deleteAll();
        outboxEventRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();

        testUser = userRepository.saveAndFlush(
                new User(
                        "Integration Test User",
                        null
                )
        );

        sourceAccount = accountRepository.saveAndFlush(
                new Account(
                        "SRC001",
                        "Source Account",
                        new BigDecimal("1000.00"),
                        testUser
                )
        );

        destinationAccount = accountRepository.saveAndFlush(
                new Account(
                        "DST001",
                        "Destination Account",
                        new BigDecimal("500.00"),
                        testUser
                )
        );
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

}
