package com.bracco.ledgerflow.outbox;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProcessedDomainEventRepository extends JpaRepository<ProcessedDomainEvent, UUID> {

    @Modifying
    @Query(value = """
            insert into processed_domain_events
                (id, event_type, aggregate_id, processed_at, payload)
            values
                (:id, :eventType, :aggregateId, :processedAt, :payload)
            on conflict (id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("eventType") String eventType,
            @Param("aggregateId") String aggregateId,
            @Param("processedAt") Instant processedAt,
            @Param("payload") String payload
    );
}
