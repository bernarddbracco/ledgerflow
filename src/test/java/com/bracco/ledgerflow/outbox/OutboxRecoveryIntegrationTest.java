package com.bracco.ledgerflow.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(properties = {
        "app.kafka.enabled=false", "app.outbox.publisher.enabled=false"
})
class OutboxRecoveryIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired OutboxEventRepository events;
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObservationRegistry observationRegistry;
    @Autowired MeterRegistry meterRegistry;

    @Test
    void failedPublicationCanBeRetriedAfterItsScheduledTime() {
        UUID id = UUID.randomUUID();
        events.saveAndFlush(new OutboxEvent(id, "test", id.toString(), "test.created",
                1, "{}", Instant.now().minusSeconds(10)));
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send("test", id.toString(), "{}"))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("offline")))
                .thenReturn(CompletableFuture.completedFuture(null));
        var publisher = new OutboxPublisherService(events, kafka, "test", observationRegistry, meterRegistry);
        try {
            int initiallyPublished = transactions.execute(status -> publisher.publishBatch());
            assertThat(initiallyPublished).isZero();
            var failed = events.findById(id).orElseThrow();
            assertThat(failed.getPublishedAt()).isNull();
            assertThat(failed.getAttempts()).isEqualTo(1);
            jdbc.update("update outbox_events set next_attempt_at = now() - interval '1 second' where id = ?", id);
            int retried = transactions.execute(status -> publisher.publishBatch());
            assertThat(retried).isEqualTo(1);
            assertThat(events.findById(id).orElseThrow().getPublishedAt()).isNotNull();
        } finally {
            events.deleteById(id);
        }
    }

    @Test
    void concurrentTransactionSkipsLockedRows() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        events.saveAndFlush(new OutboxEvent(first, "test", first.toString(), "test.created",
                1, "{}", Instant.now().minusSeconds(20)));
        events.saveAndFlush(new OutboxEvent(second, "test", second.toString(), "test.created",
                1, "{}", Instant.now().minusSeconds(10)));
        try {
            transactions.executeWithoutResult(status -> {
                var locked = events.lockNextBatch(1);
                assertThat(locked).extracting(OutboxEvent::getId).containsExactly(first);
                var other = CompletableFuture.supplyAsync(() ->
                        transactions.execute(inner -> events.lockNextBatch(1).getFirst().getId()));
                try {
                    assertThat(other.get(5, TimeUnit.SECONDS)).isEqualTo(second);
                } catch (Exception exception) {
                    throw new AssertionError("Concurrent batch did not skip the locked row", exception);
                }
            });
        } finally {
            events.deleteById(first);
            events.deleteById(second);
        }
    }
}
