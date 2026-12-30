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

@Service
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class MarketDataOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(MarketDataOutboxPublisher.class);
    private static final int BATCH_SIZE = 50;

    private final MarketDataOutboxTransactionService transactions;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;

    public MarketDataOutboxPublisher(
            MarketDataOutboxTransactionService transactions,
            KafkaTemplate<String, String> kafkaTemplate,
            @Value("${app.kafka.topic:ledgerflow.domain-events}") String topic) {
        this.transactions = transactions;
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    public int publishBatch() {
        List<MarketDataOutboxTransactionService.ClaimedEvent> events =
                transactions.claimNextBatch(BATCH_SIZE);
        int published = 0;

        for (var event : events) {
            try {
                kafkaTemplate.send(topic, event.aggregateId(), event.payload()).get(10, TimeUnit.SECONDS);
                transactions.markPublished(event.id(), event.claimToken());
                published++;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                transactions.markFailed(event.id(), event.claimToken(),
                        "Publishing interrupted", nextAttempt(event.attempts()));
                log.warn("Market Data outbox publishing interrupted for event {}", event.id());
                break;
            } catch (Exception exception) {
                String message = exception.getMessage() == null
                        ? exception.getClass().getSimpleName() : exception.getMessage();
                transactions.markFailed(event.id(), event.claimToken(),
                        message, nextAttempt(event.attempts()));
                log.warn("Could not publish Market Data event {}; it will be retried",
                        event.id(), exception);
            }
        }
        return published;
    }

    private Instant nextAttempt(int currentAttempts) {
        long delaySeconds = Math.min(300L, 1L << Math.min(currentAttempts, 8));
        return Instant.now().plusSeconds(delaySeconds);
    }
}
