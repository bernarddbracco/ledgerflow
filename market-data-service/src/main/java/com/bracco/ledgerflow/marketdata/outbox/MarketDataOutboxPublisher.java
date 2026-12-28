package com.bracco.ledgerflow.marketdata.outbox;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class MarketDataOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(MarketDataOutboxPublisher.class);
    private static final int BATCH_SIZE = 50;

    private final MarketDataOutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;

    public MarketDataOutboxPublisher(MarketDataOutboxEventRepository repository,
            KafkaTemplate<String, String> kafkaTemplate,
            @Value("${app.kafka.topic:ledgerflow.domain-events}") String topic) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    @Transactional
    public int publishBatch() {
        List<MarketDataOutboxEvent> events = repository.lockNextBatch(BATCH_SIZE);
        int published = 0;
        for (MarketDataOutboxEvent event : events) {
            try {
                kafkaTemplate.send(topic, event.getAggregateId(), event.getPayload()).get(10, TimeUnit.SECONDS);
                event.markPublished(Instant.now());
                published++;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                event.markFailed("Publishing interrupted", nextAttempt(event.getAttempts()));
                log.warn("Market Data outbox publishing interrupted for event {}", event.getId());
                break;
            } catch (Exception exception) {
                String message = exception.getMessage() == null
                        ? exception.getClass().getSimpleName() : exception.getMessage();
                event.markFailed(message, nextAttempt(event.getAttempts()));
                log.warn("Could not publish Market Data event {}; it will be retried",
                        event.getId(), exception);
            }
        }
        return published;
    }

    private Instant nextAttempt(int currentAttempts) {
        long delaySeconds = Math.min(300L, 1L << Math.min(currentAttempts, 8));
        return Instant.now().plusSeconds(delaySeconds);
    }
}
