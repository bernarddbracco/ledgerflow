package com.bracco.ledgerflow.marketdata.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "market_data_outbox_events")
public class MarketDataOutboxEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "aggregate_type", nullable = false, length = 100)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, length = 100)
    private String aggregateId;

    @Column(name = "event_type", nullable = false, length = 150)
    private String eventType;

    @Column(name = "schema_version", nullable = false)
    private int schemaVersion;

    @Column(nullable = false, columnDefinition = "text")
    private String payload;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "claim_token")
    private UUID claimToken;

    @Column(name = "claimed_until")
    private Instant claimedUntil;

    protected MarketDataOutboxEvent() {
    }

    public MarketDataOutboxEvent(UUID id, String aggregateType, String aggregateId, String eventType,
            int schemaVersion, String payload, Instant occurredAt) {
        this.id = id;
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.eventType = eventType;
        this.schemaVersion = schemaVersion;
        this.payload = payload;
        this.occurredAt = occurredAt;
        this.nextAttemptAt = occurredAt;
    }

    @PrePersist
    protected void initializeTimestamps() {
        if (occurredAt == null) {
            occurredAt = Instant.now();
        }
        if (nextAttemptAt == null) {
            nextAttemptAt = occurredAt;
        }
    }

    public void claim(UUID token, Instant until) {
        this.claimToken = token;
        this.claimedUntil = until;
    }

    public void markPublished(UUID token, Instant publishedAt) {
        if (!isClaimedBy(token)) return;
        this.publishedAt = publishedAt;
        this.lastError = null;
        this.claimToken = null;
        this.claimedUntil = null;
    }

    public void markFailed(UUID token, String error, Instant retryAt) {
        if (!isClaimedBy(token)) return;
        attempts++;
        lastError = error == null ? "Unknown publishing error"
                : error.substring(0, Math.min(error.length(), 1000));
        nextAttemptAt = retryAt;
        this.claimToken = null;
        this.claimedUntil = null;
    }

    private boolean isClaimedBy(UUID token) {
        return token != null && token.equals(this.claimToken);
    }

    public UUID getId() { return id; }
    public String getAggregateId() { return aggregateId; }
    public String getPayload() { return payload; }
    public int getAttempts() { return attempts; }
}
