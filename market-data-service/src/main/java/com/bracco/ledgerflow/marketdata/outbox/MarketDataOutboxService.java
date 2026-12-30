package com.bracco.ledgerflow.marketdata.outbox;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class MarketDataOutboxService {

    private static final int EVENT_SCHEMA_VERSION = 1;
    private final MarketDataOutboxEventRepository repository;
    private final JsonMapper jsonMapper;

    public MarketDataOutboxService(MarketDataOutboxEventRepository repository, JsonMapper jsonMapper) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional
    public UUID record(String eventType, String aggregateType, String aggregateId, Map<String, Object> data) {
        Instant occurredAt = Instant.now();
        UUID eventId = UUID.randomUUID();

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", eventType);
        envelope.put("schemaVersion", EVENT_SCHEMA_VERSION);
        envelope.put("aggregateType", aggregateType);
        envelope.put("aggregateId", aggregateId);
        envelope.put("occurredAt", occurredAt);
        envelope.put("data", data);

        String payload = jsonMapper.writeValueAsString(envelope);
        repository.save(new MarketDataOutboxEvent(eventId, aggregateType, aggregateId,
                eventType, EVENT_SCHEMA_VERSION, payload, occurredAt));
        return eventId;
    }
}
