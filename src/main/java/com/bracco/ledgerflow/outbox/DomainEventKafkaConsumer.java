package com.bracco.ledgerflow.outbox;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import com.bracco.ledgerflow.portfolio.InvestmentPositionProjectionService;
import com.bracco.ledgerflow.instrument.MarketPriceProjectionService;
import com.bracco.ledgerflow.instrument.UnmappedMarketDataInstrumentException;
import com.bracco.ledgerflow.referenceindex.EconomicIndicatorProjectionService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "app.kafka.consumer.enabled", havingValue = "true", matchIfMissing = true)
public class DomainEventKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(DomainEventKafkaConsumer.class);
    private final JsonMapper jsonMapper;
    private final ProcessedDomainEventService processedEventService;
    private final InvestmentPositionProjectionService positionProjectionService;
    private final MarketPriceProjectionService marketPriceProjectionService;
    private final EconomicIndicatorProjectionService economicIndicatorProjectionService;
    private final UnmatchedMarketPriceEventService unmatchedMarketPriceEventService;

    public DomainEventKafkaConsumer(
            JsonMapper jsonMapper,
            ProcessedDomainEventService processedEventService,
            InvestmentPositionProjectionService positionProjectionService,
            MarketPriceProjectionService marketPriceProjectionService,
            EconomicIndicatorProjectionService economicIndicatorProjectionService,
            UnmatchedMarketPriceEventService unmatchedMarketPriceEventService) {
        this.jsonMapper = jsonMapper;
        this.processedEventService = processedEventService;
        this.positionProjectionService = positionProjectionService;
        this.marketPriceProjectionService = marketPriceProjectionService;
        this.economicIndicatorProjectionService = economicIndicatorProjectionService;
        this.unmatchedMarketPriceEventService = unmatchedMarketPriceEventService;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.domain-events:ledgerflow.domain-events}",
            groupId = "${spring.kafka.consumer.group-id:ledgerflow-domain-events}"
    )
    public void consume(String payload) {
        JsonNode event = jsonMapper.readTree(payload);
        UUID eventId = UUID.fromString(requiredText(event, "eventId"));
        String eventType = requiredText(event, "eventType");
        String aggregateId = requiredText(event, "aggregateId");

        boolean firstDelivery;
        if ("investment.transaction.created".equals(eventType)) {
            firstDelivery = processedEventService.processIfNew(
                    eventId,
                    eventType,
                    aggregateId,
                    payload,
                    () -> positionProjectionService.applyInvestmentTransactionCreated(event)
            );
        } else if ("market.price.updated".equals(eventType)) {
            try {
                firstDelivery = processedEventService.processIfNew(
                        eventId,
                        eventType,
                        aggregateId,
                        payload,
                        () -> marketPriceProjectionService.applyMarketPriceUpdated(event)
                );
            } catch (UnmappedMarketDataInstrumentException exception) {
                // The projection transaction has rolled back; persist quarantine separately, then ACK Kafka.
                unmatchedMarketPriceEventService.record(eventId, eventType, aggregateId, payload, exception);
                log.warn("Quarantined market price event {} for {}:{} ({})",
                        eventId, exception.getProviderCode(), exception.getProviderIdentifier(),
                        exception.getReasonCode());
                return;
            }
        } else if ("market.indicator.observation.updated".equals(eventType)) {
            firstDelivery = processedEventService.processIfNew(
                    eventId,
                    eventType,
                    aggregateId,
                    payload,
                    () -> economicIndicatorProjectionService.applyMarketIndicatorObservationUpdated(event)
            );
        } else {
            firstDelivery = processedEventService.recordIfNew(
                    eventId, eventType, aggregateId, payload);
        }

        if (firstDelivery) {
            log.info("Recorded domain event {} ({})", eventId, eventType);
        } else {
            log.debug("Ignored duplicate domain event {} ({})", eventId, eventType);
        }
    }

    private String requiredText(JsonNode event, String field) {
        JsonNode value = event.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Domain event field '" + field + "' is required");
        }
        return value.asString();
    }
}
