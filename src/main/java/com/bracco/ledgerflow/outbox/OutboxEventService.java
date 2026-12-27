package com.bracco.ledgerflow.outbox;

import com.bracco.ledgerflow.transfer.Transfer;
import com.github.f4b6a3.uuid.UuidCreator;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class OutboxEventService {

    private static final int EVENT_SCHEMA_VERSION = 1;
    private final OutboxEventRepository repository;
    private final JsonMapper jsonMapper;

    public OutboxEventService(OutboxEventRepository repository, JsonMapper jsonMapper) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
    }

    public OutboxEvent recordTransferCompleted(Transfer transfer) {
        Instant occurredAt = Instant.now();
        var eventId = UuidCreator.getTimeOrderedEpoch();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("transferId", transfer.getId());
        data.put("ownerId", transfer.getOwner().getId());
        data.put("sourceAccountId", transfer.getSourceAccount().getId());
        data.put("destinationAccountId", transfer.getDestinationAccount().getId());
        // Financial amounts are strings in event contracts to preserve decimal precision.
        data.put("amount", transfer.getAmount().toPlainString());

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", "account.transfer.completed");
        envelope.put("schemaVersion", EVENT_SCHEMA_VERSION);
        envelope.put("aggregateType", "Transfer");
        envelope.put("aggregateId", transfer.getId().toString());
        envelope.put("occurredAt", occurredAt);
        envelope.put("data", data);

        OutboxEvent event = new OutboxEvent(
                eventId,
                "Transfer",
                transfer.getId().toString(),
                "account.transfer.completed",
                EVENT_SCHEMA_VERSION,
                jsonMapper.writeValueAsString(envelope),
                occurredAt
        );
        return repository.save(event);
    }
}
