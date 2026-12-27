package com.bracco.ledgerflow.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.kafka.consumer.enabled", havingValue = "true", matchIfMissing = true)
public class DomainEventKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(DomainEventKafkaConsumer.class);
    private final ObjectMapper objectMapper;
    private final ProcessedDomainEventService processedEventService;

    public DomainEventKafkaConsumer(
            ObjectMapper objectMapper,
            ProcessedDomainEventService processedEventService) {
        this.objectMapper = objectMapper;
        this.processedEventService = processedEventService;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.domain-events:ledgerflow.domain-events}",
            groupId = "${spring.kafka.consumer.group-id:ledgerflow-domain-events}"
    )
    public void consume(String payload) throws IOException {
        JsonNode event = objectMapper.readTree(payload);
        UUID eventId = UUID.fromString(requiredText(event, "eventId"));
        String eventType = requiredText(event, "eventType");
        String aggregateId = requiredText(event, "aggregateId");

        boolean firstDelivery = processedEventService.recordIfNew(
                eventId, eventType, aggregateId, payload);

        if (firstDelivery) {
            log.info("Recorded domain event {} ({})", eventId, eventType);
        } else {
            log.debug("Ignored duplicate domain event {} ({})", eventId, eventType);
        }
    }

    private String requiredText(JsonNode event, String field) {
        JsonNode value = event.get(field);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException("Domain event field '" + field + "' is required");
        }
        return value.asText();
    }
}
