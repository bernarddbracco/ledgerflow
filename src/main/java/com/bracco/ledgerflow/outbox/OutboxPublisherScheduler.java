package com.bracco.ledgerflow.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisherScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisherScheduler.class);
    private final OutboxPublisherService publisherService;

    public OutboxPublisherScheduler(OutboxPublisherService publisherService) {
        this.publisherService = publisherService;
    }

    @Scheduled(fixedDelayString = "${app.outbox.publisher.fixed-delay:1000}")
    public void publishPendingEvents() {
        int published = publisherService.publishBatch();
        if (published > 0) {
            log.info("Published {} outbox event(s) to Kafka", published);
        }
    }
}
