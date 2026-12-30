package com.bracco.ledgerflow.marketdata.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MarketDataOutboxTransactionService {

    private final MarketDataOutboxEventRepository repository;
    private final long claimLeaseSeconds;

    public MarketDataOutboxTransactionService(
            MarketDataOutboxEventRepository repository,
            @Value("${app.outbox.publisher.claim-lease-seconds:600}") long claimLeaseSeconds) {
        this.repository = repository;
        this.claimLeaseSeconds = Math.max(60, claimLeaseSeconds);
    }

    @Transactional
    public List<ClaimedEvent> claimNextBatch(int batchSize) {
        Instant now = Instant.now();
        return repository.lockNextBatch(batchSize).stream()
                .map(event -> {
                    UUID claimToken = UUID.randomUUID();
                    event.claim(claimToken, now.plusSeconds(claimLeaseSeconds));
                    return new ClaimedEvent(event.getId(), event.getAggregateId(),
                            event.getPayload(), event.getAttempts(), claimToken);
                })
                .toList();
    }

    @Transactional
    public void markPublished(UUID eventId, UUID claimToken) {
        repository.findById(eventId).ifPresent(event -> event.markPublished(claimToken, Instant.now()));
    }

    @Transactional
    public void markFailed(UUID eventId, UUID claimToken, String error, Instant retryAt) {
        repository.findById(eventId).ifPresent(event -> event.markFailed(claimToken, error, retryAt));
    }

    public record ClaimedEvent(UUID id, String aggregateId, String payload, int attempts, UUID claimToken) {
    }
}
