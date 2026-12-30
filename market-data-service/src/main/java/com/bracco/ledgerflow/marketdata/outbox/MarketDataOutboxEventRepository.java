package com.bracco.ledgerflow.marketdata.outbox;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarketDataOutboxEventRepository extends JpaRepository<MarketDataOutboxEvent, UUID> {

    @Query(value = """
            select *
            from market_data_outbox_events
            where published_at is null
              and next_attempt_at <= now()
              and (claimed_until is null or claimed_until <= now())
            order by occurred_at asc
            limit :batchSize
            for update skip locked
            """, nativeQuery = true)
    List<MarketDataOutboxEvent> lockNextBatch(@Param("batchSize") int batchSize);
}
