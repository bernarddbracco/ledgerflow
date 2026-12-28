package com.bracco.ledgerflow.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.listener.RetryListener;

public class KafkaRetryMetricsListener implements RetryListener {

    private final Counter deliveryRetries;
    private final Counter deadLetterPublications;
    private final Counter deadLetterPublicationFailures;

    public KafkaRetryMetricsListener(MeterRegistry meterRegistry) {
        this.deliveryRetries = Counter.builder("ledgerflow.kafka.delivery.retry")
                .description("Kafka record delivery attempts that failed and will be retried")
                .register(meterRegistry);
        this.deadLetterPublications = Counter.builder("ledgerflow.kafka.dlt.published")
                .description("Records successfully recovered to the Dead Letter Topic")
                .register(meterRegistry);
        this.deadLetterPublicationFailures = Counter.builder("ledgerflow.kafka.dlt.publish.failure")
                .description("Failed attempts to publish records to the Dead Letter Topic")
                .register(meterRegistry);
    }

    @Override
    public void failedDelivery(ConsumerRecord<?, ?> record, Exception exception, int deliveryAttempt) {
        deliveryRetries.increment();
    }

    @Override
    public void recovered(ConsumerRecord<?, ?> record, Exception exception) {
        deadLetterPublications.increment();
    }

    @Override
    public void recoveryFailed(
            ConsumerRecord<?, ?> record,
            Exception original,
            Exception failure) {
        deadLetterPublicationFailures.increment();
    }
}
