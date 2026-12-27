package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.portfolio.PortfolioPosition;
import com.bracco.ledgerflow.portfolio.PortfolioPositionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class MarketPriceProjectionService {

    private final InvestmentInstrumentRepository instrumentRepository;
    private final PortfolioPositionRepository positionRepository;

    public MarketPriceProjectionService(
            InvestmentInstrumentRepository instrumentRepository,
            PortfolioPositionRepository positionRepository) {
        this.instrumentRepository = instrumentRepository;
        this.positionRepository = positionRepository;
    }

    @Transactional
    public void applyMarketPriceUpdated(JsonNode event) {
        JsonNode data = event.get("data");
        if (data == null || !data.isObject()) {
            throw new IllegalArgumentException("Market price event data is required");
        }

        UUID instrumentId = UUID.fromString(requiredText(data, "instrumentId"));
        UUID eventId = UUID.fromString(requiredText(event, "eventId"));
        BigDecimal price = new BigDecimal(requiredText(data, "price"));
        String currency = requiredText(data, "currency");
        Instant effectiveAt = Instant.parse(requiredText(data, "effectiveAt"));
        Instant eventAt = Instant.parse(requiredText(event, "occurredAt"));

        InvestmentInstrument instrument = instrumentRepository.findById(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        if (!instrument.getCurrency().equals(currency)) {
            throw new IllegalStateException("Market price currency does not match the instrument currency");
        }

        var positions = positionRepository.findAllByInstrumentIdForUpdate(instrumentId);
        for (PortfolioPosition position : positions) {
            position.updateMarketPrice(price, currency, effectiveAt, eventId, eventAt);
        }
        if (!positions.isEmpty()) {
            positionRepository.saveAllAndFlush(positions);
        }
    }

    private String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Market price event field '" + field + "' is required");
        }
        return value.asString();
    }
}
