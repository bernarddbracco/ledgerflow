package com.bracco.ledgerflow.marketdata.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class MarketDataOutboxScheduler {

    private final MarketDataOutboxPublisher publisher;

    public MarketDataOutboxScheduler(MarketDataOutboxPublisher publisher) {
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${app.outbox.publisher.fixed-delay:1000}")
    public void publishPendingEvents() {
        publisher.publishBatch();
    }
}
