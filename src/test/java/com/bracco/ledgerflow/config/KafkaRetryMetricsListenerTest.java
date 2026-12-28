package com.bracco.ledgerflow.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

class KafkaRetryMetricsListenerTest {

    @Test
    void recordsRetryAndDeadLetterOutcomesWithoutRecordIdentifiers() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        KafkaRetryMetricsListener listener = new KafkaRetryMetricsListener(registry);
        ConsumerRecord<String, String> record =
                new ConsumerRecord<>("ledgerflow.domain-events", 0, 12L, "aggregate", "{}");

        listener.failedDelivery(record, new IllegalStateException("processing failed"), 2);
        listener.recovered(record, new IllegalStateException("processing failed"));
        listener.recoveryFailed(
                record,
                new IllegalStateException("processing failed"),
                new IllegalStateException("DLT unavailable"));

        assertThat(registry.get("ledgerflow.kafka.delivery.retry").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("ledgerflow.kafka.dlt.published").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("ledgerflow.kafka.dlt.publish.failure").counter().count()).isEqualTo(1.0);
    }
}
