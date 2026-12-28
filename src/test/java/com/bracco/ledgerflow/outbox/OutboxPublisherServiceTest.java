package com.bracco.ledgerflow.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

class OutboxPublisherServiceTest {

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final OutboxPublisherService publisher =
            new OutboxPublisherService(repository, kafka, "test-topic",
                    ObservationRegistry.create(), meterRegistry);

    @Test
    void marksAcknowledgedEventsAsPublished() {
        OutboxEvent event = event("portfolio-1");
        when(repository.lockNextBatch(50)).thenReturn(List.of(event));
        when(kafka.send("test-topic", "portfolio-1", "{}"))
                .thenReturn(CompletableFuture.completedFuture(null));

        assertThat(publisher.publishBatch()).isEqualTo(1);
        assertThat(event.getPublishedAt()).isNotNull();
        assertThat(event.getLastError()).isNull();
        assertThat(meterRegistry.get("ledgerflow.outbox.publish.success").counter().count()).isEqualTo(1.0);
    }

    @Test
    void schedulesFailedEventAndContinuesWithRemainingEvents() {
        OutboxEvent failed = event("portfolio-1");
        OutboxEvent successful = event("portfolio-2");
        Instant before = Instant.now();
        when(repository.lockNextBatch(50)).thenReturn(List.of(failed, successful));
        when(kafka.send("test-topic", "portfolio-1", "{}"))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker unavailable")));
        when(kafka.send("test-topic", "portfolio-2", "{}"))
                .thenReturn(CompletableFuture.completedFuture(null));

        assertThat(publisher.publishBatch()).isEqualTo(1);
        assertThat(failed.getPublishedAt()).isNull();
        assertThat(failed.getAttempts()).isEqualTo(1);
        assertThat(failed.getNextAttemptAt()).isAfter(before);
        assertThat(failed.getLastError()).isNotBlank();
        assertThat(successful.getPublishedAt()).isNotNull();
        assertThat(meterRegistry.get("ledgerflow.outbox.publish.failure").counter().count()).isEqualTo(1.0);
        assertThat(meterRegistry.get("ledgerflow.outbox.publish.success").counter().count()).isEqualTo(1.0);
    }

    @Test
    void emptyBatchDoesNotPublish() {
        when(repository.lockNextBatch(50)).thenReturn(List.of());
        assertThat(publisher.publishBatch()).isZero();
        verify(kafka, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void publishesTheSameEventWhenBrokerRecovers() {
        OutboxEvent event = event("portfolio-1");
        when(repository.lockNextBatch(50)).thenReturn(List.of(event));
        when(kafka.send("test-topic", "portfolio-1", "{}"))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("offline")))
                .thenReturn(CompletableFuture.completedFuture(null));

        assertThat(publisher.publishBatch()).isZero();
        assertThat(event.getPublishedAt()).isNull();
        assertThat(publisher.publishBatch()).isEqualTo(1);
        assertThat(event.getPublishedAt()).isNotNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        verify(kafka, times(2)).send("test-topic", "portfolio-1", "{}");
    }

    private OutboxEvent event(String aggregateId) {
        return new OutboxEvent(UUID.randomUUID(), "portfolio", aggregateId,
                "test.created", 1, "{}", Instant.now());
    }
}
