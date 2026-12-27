package com.bracco.ledgerflow.outbox;

import com.bracco.ledgerflow.transfer.Transfer;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class OutboxEventService {

    private static final int EVENT_SCHEMA_VERSION = 1;
    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    public OutboxEventService(OutboxEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public OutboxEvent recordTransferCompleted(Transfer transfer) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("transferId", transfer.getId());
        data.put("ownerId", transfer.getOwner().getId());
        data.put("sourceAccountId", transfer.getSourceAccount().getId());
        data.put("destinationAccountId", transfer.getDestinationAccount().getId());
        data.put("amount", transfer.getAmount().toPlainString());
        data.put("occurredAt", Instant.now());

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", null);
        envelope.put("eventType", "account.transfer.completed");
        envelope.put("schemaVersion", EVENT_SCHEMA_VERSION);
        envelope.put("aggregateType", "Transfer");
        envelope.put("aggregateId", transfer.getId().toString());
        envelope.put("occurredAt", Instant.now());
        envelope.put("data", data);

        try {
            // The event ID is also the outbox primary key; the consumer can deduplicate on it.
            OutboxEvent event = new OutboxEvent(
                    "Transfer",
                    transfer.getId().toString(),
                    "account.transfer.completed",
                    EVENT_SCHEMA_VERSION,
                    "{}"
            );
            envelope.put("eventId", event.getId());
            event = new OutboxEvent(
                    "Transfer",
                    transfer.getId().toString(),
                    "account.transfer.completed",
                    EVENT_SCHEMA_VERSION,
                    objectMapper.writeValueAsString(envelope)
            );
            return repository.save(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize transfer event", exception);
        }
    }
}
