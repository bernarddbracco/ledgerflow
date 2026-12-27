package com.bracco.ledgerflow.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "processed_domain_events")
public class ProcessedDomainEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "event_type", nullable = false, length = 150)
    private String eventType;

    @Column(name = "aggregate_id", nullable = false, length = 100)
    private String aggregateId;

    @Column(name = "processed_at", nullable = false, updatable = false)
    private Instant processedAt;

    @Column(nullable = false, columnDefinition = "text")
    private String payload;

    protected ProcessedDomainEvent() {
    }

    public ProcessedDomainEvent(UUID id, String eventType, String aggregateId,
                                Instant processedAt, String payload) {
        this.id = id;
        this.eventType = eventType;
        this.aggregateId = aggregateId;
        this.processedAt = processedAt;
        this.payload = payload;
    }

    public UUID getId() { return id; }
    public String getEventType() { return eventType; }
    public String getAggregateId() { return aggregateId; }
    public Instant getProcessedAt() { return processedAt; }
    public String getPayload() { return payload; }
}
