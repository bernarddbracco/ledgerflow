package com.bracco.ledgerflow.outbox;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProcessedDomainEventService {

    private final ProcessedDomainEventRepository repository;

    public ProcessedDomainEventService(ProcessedDomainEventRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public boolean recordIfNew(UUID eventId, String eventType, String aggregateId, String payload) {
        return processIfNew(eventId, eventType, aggregateId, payload, () -> { });
    }

    /**
     * Claims the event and applies its database projection in one transaction.
     * If the projection fails, the inbox insert rolls back and Kafka can retry.
     */
    @Transactional
    public boolean processIfNew(
            UUID eventId,
            String eventType,
            String aggregateId,
            String payload,
            Runnable projectionEffect) {
        if (eventId == null || eventType == null || eventType.isBlank()
                || aggregateId == null || aggregateId.isBlank() || payload == null
                || projectionEffect == null) {
            throw new IllegalArgumentException("A complete domain event is required");
        }

        int inserted = repository.insertIfAbsent(
                eventId, eventType, aggregateId, Instant.now(), payload);
        if (inserted == 1) {
            projectionEffect.run();
            return true;
        }

        ProcessedDomainEvent previous = repository.findById(eventId)
                .orElseThrow(() -> new IllegalStateException(
                        "Event conflict was reported but the existing event could not be found"));
        if (!previous.getEventType().equals(eventType)
                || !previous.getAggregateId().equals(aggregateId)
                || !previous.getPayload().equals(payload)) {
            throw new IllegalStateException("A domain event ID was reused with a different payload");
        }
        return false;
    }
}
