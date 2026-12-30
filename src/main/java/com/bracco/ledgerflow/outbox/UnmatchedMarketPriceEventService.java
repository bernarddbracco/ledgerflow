package com.bracco.ledgerflow.outbox;

import com.bracco.ledgerflow.instrument.MarketPriceProjectionService;
import com.bracco.ledgerflow.instrument.UnmappedMarketDataInstrumentException;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Durable quarantine for valid provider price events that cannot yet be mapped to a Core instrument.
 * Events are acknowledged after persistence and are replayed only on explicit request.
 */
@Service
public class UnmatchedMarketPriceEventService {
    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;
    private final ProcessedDomainEventService processedEventService;
    private final MarketPriceProjectionService marketPriceProjectionService;

    public UnmatchedMarketPriceEventService(
            JdbcTemplate jdbc,
            JsonMapper jsonMapper,
            ProcessedDomainEventService processedEventService,
            MarketPriceProjectionService marketPriceProjectionService) {
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
        this.processedEventService = processedEventService;
        this.marketPriceProjectionService = marketPriceProjectionService;
    }

    @Transactional
    public void record(
            UUID eventId,
            String eventType,
            String aggregateId,
            String payload,
            UnmappedMarketDataInstrumentException reason) {
        if (eventId == null || eventType == null || aggregateId == null || payload == null || reason == null) {
            throw new IllegalArgumentException("A complete unmatched market-price event is required");
        }
        String status = "IDENTIFIER_MISMATCH".equals(reason.getReasonCode())
                ? "NEEDS_REVIEW" : "WAITING_FOR_INSTRUMENT";
        Timestamp now = Timestamp.from(Instant.now());
        int affected = jdbc.update("""
                INSERT INTO public.unmatched_market_price_events
                    (event_id, event_type, aggregate_id, provider_code, provider_identifier,
                     canonical_key, reason_code, payload, status, delivery_count, first_seen_at, last_seen_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?)
                ON CONFLICT (event_id) DO UPDATE
                SET delivery_count = unmatched_market_price_events.delivery_count + 1,
                    last_seen_at = EXCLUDED.last_seen_at,
                    status = CASE
                        WHEN unmatched_market_price_events.status = 'REPLAYED'
                        THEN unmatched_market_price_events.status
                        ELSE EXCLUDED.status
                    END
                WHERE unmatched_market_price_events.event_type = EXCLUDED.event_type
                  AND unmatched_market_price_events.aggregate_id = EXCLUDED.aggregate_id
                  AND unmatched_market_price_events.payload = EXCLUDED.payload
                """,
                eventId, eventType, aggregateId, reason.getProviderCode(), reason.getProviderIdentifier(),
                blankToNull(reason.getCanonicalKey()), reason.getReasonCode(), payload, status,
                now, now);
        if (affected != 1) {
            throw new IllegalStateException("A market-price event ID was reused with a different payload");
        }
    }

    /**
     * Replays one quarantined event after its provider identifier has been mapped to a Core instrument.
     * If mapping is still missing, the transaction rolls back and the event remains quarantined.
     */
    @Transactional(readOnly = true)
    public java.util.List<UnmatchedMarketPriceEventSummary> findPending() {
        return jdbc.query("""
                SELECT event_id, provider_code, provider_identifier, canonical_key,
                       reason_code, status, delivery_count, first_seen_at, last_seen_at
                FROM public.unmatched_market_price_events
                WHERE status IN ('WAITING_FOR_INSTRUMENT', 'NEEDS_REVIEW')
                ORDER BY first_seen_at ASC
                LIMIT 500
                """,
                (rs, rowNum) -> new UnmatchedMarketPriceEventSummary(
                        rs.getObject("event_id", UUID.class),
                        rs.getString("provider_code"),
                        rs.getString("provider_identifier"),
                        rs.getString("canonical_key"),
                        rs.getString("reason_code"),
                        rs.getString("status"),
                        rs.getInt("delivery_count"),
                        rs.getTimestamp("first_seen_at").toInstant(),
                        rs.getTimestamp("last_seen_at").toInstant()));
    }

    @Transactional(readOnly = true)
    public java.util.List<UUID> findWaitingEventIdsForIdentifiers(java.util.Collection<String> identifiers) {
        var normalized = identifiers == null ? java.util.List.<String>of() : identifiers.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.trim().toUpperCase(java.util.Locale.ROOT))
                .distinct()
                .toList();
        if (normalized.isEmpty()) return java.util.List.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(normalized.size(), "?"));
        return jdbc.query(
                "SELECT event_id FROM public.unmatched_market_price_events "
                        + "WHERE status = 'WAITING_FOR_INSTRUMENT' "
                        + "AND upper(provider_identifier) IN (" + placeholders + ") "
                        + "ORDER BY first_seen_at",
                (rs, rowNum) -> rs.getObject("event_id", UUID.class),
                normalized.toArray());
    }

    @Transactional
    public void markNeedsReview(UUID eventId, String reasonCode) {
        jdbc.update("""
                UPDATE public.unmatched_market_price_events
                SET status = 'NEEDS_REVIEW', reason_code = ?, last_seen_at = CURRENT_TIMESTAMP
                WHERE event_id = ? AND status = 'WAITING_FOR_INSTRUMENT'
                """, reasonCode, eventId);
    }

    @Transactional
    public void replay(UUID eventId) {
        replay(eventId, false);
    }

    @Transactional
    public void replay(UUID eventId, boolean confirmIdentifierMatch) {
        var rows = jdbc.query("""
                SELECT event_type, aggregate_id, payload, status
                FROM public.unmatched_market_price_events
                WHERE event_id = ?
                FOR UPDATE
                """,
                (rs, rowNum) -> new ReplayRow(
                        rs.getString("event_type"),
                        rs.getString("aggregate_id"),
                        rs.getString("payload"),
                        rs.getString("status")),
                eventId);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Unmatched market-price event was not found");
        }
        ReplayRow row = rows.getFirst();
        if ("REPLAYED".equals(row.status())) return;
        if ("NEEDS_REVIEW".equals(row.status()) && !confirmIdentifierMatch) {
            throw new IllegalStateException("This event requires identifier review before replay");
        }
        JsonNode event = jsonMapper.readTree(row.payload());
        processedEventService.processIfNew(
                eventId, row.eventType(), row.aggregateId(), row.payload(),
                () -> marketPriceProjectionService.applyMarketPriceUpdated(event));
        jdbc.update("""
                UPDATE public.unmatched_market_price_events
                SET status = 'REPLAYED', replayed_at = CURRENT_TIMESTAMP, last_seen_at = CURRENT_TIMESTAMP
                WHERE event_id = ?
                """, eventId);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private record ReplayRow(String eventType, String aggregateId, String payload, String status) { }
}
