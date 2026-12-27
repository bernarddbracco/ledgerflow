package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.investment.InvestmentTransactionSide;
import com.bracco.ledgerflow.instrument.InstrumentNotFoundException;
import com.bracco.ledgerflow.instrument.InvestmentInstrument;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import com.bracco.ledgerflow.instrument.InstrumentPrice;
import com.bracco.ledgerflow.instrument.InstrumentPriceRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class InvestmentPositionProjectionService {

    private final PortfolioRepository portfolioRepository;
    private final InvestmentInstrumentRepository instrumentRepository;
    private final PortfolioPositionRepository positionRepository;
    private final InstrumentPriceRepository instrumentPriceRepository;

    public InvestmentPositionProjectionService(
            PortfolioRepository portfolioRepository,
            InvestmentInstrumentRepository instrumentRepository,
            PortfolioPositionRepository positionRepository,
            InstrumentPriceRepository instrumentPriceRepository) {
        this.portfolioRepository = portfolioRepository;
        this.instrumentRepository = instrumentRepository;
        this.positionRepository = positionRepository;
        this.instrumentPriceRepository = instrumentPriceRepository;
    }

    @Transactional
    public void applyInvestmentTransactionCreated(JsonNode event) {
        JsonNode data = event.get("data");
        if (data == null || !data.isObject()) {
            throw new IllegalArgumentException("Investment transaction event data is required");
        }

        UUID ownerId = UUID.fromString(requiredText(data, "ownerId"));
        UUID portfolioId = UUID.fromString(requiredText(data, "portfolioId"));
        UUID instrumentId = UUID.fromString(requiredText(data, "instrumentId"));
        UUID eventId = UUID.fromString(requiredText(event, "eventId"));
        InvestmentTransactionSide side = InvestmentTransactionSide.valueOf(requiredText(data, "side"));
        BigDecimal quantity = new BigDecimal(requiredText(data, "quantity"));
        BigDecimal netAmount = new BigDecimal(requiredText(data, "netAmount"));
        String currency = requiredText(data, "currency");
        Instant eventAt = Instant.parse(requiredText(event, "occurredAt"));

        // Serializes projection updates for all instruments within one portfolio.
        Portfolio portfolio = portfolioRepository.findByIdAndOwnerIdForUpdate(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        InvestmentInstrument instrument = instrumentRepository.findById(instrumentId)
                .orElseThrow(() -> new InstrumentNotFoundException(instrumentId));
        if (!instrument.getCurrency().equals(currency)) {
            throw new IllegalStateException("Transaction currency does not match the instrument currency");
        }

        PortfolioPosition position = positionRepository
                .findByPortfolioIdAndInstrumentIdForUpdate(portfolioId, instrumentId)
                .orElseGet(() -> new PortfolioPosition(portfolio, instrument, currency));

        if (!position.getCurrency().equals(currency)) {
            throw new IllegalStateException("A portfolio position cannot mix instrument currencies");
        }

        position.apply(side, quantity, netAmount, eventId, eventAt);
        // A price snapshot may have been committed before this transaction event was consumed.
        instrumentPriceRepository.findTopByInstrumentIdOrderByEffectiveAtDescRecordedAtDesc(instrumentId)
                .ifPresent(latestPrice -> position.updateMarketPrice(
                        latestPrice.getPrice(),
                        latestPrice.getCurrency(),
                        latestPrice.getEffectiveAt(),
                        latestPrice.getId(),
                        latestPrice.getRecordedAt()
                ));
        positionRepository.saveAndFlush(position);
    }

    @Transactional(readOnly = true)
    public java.util.List<PortfolioPosition> getPositions(UUID portfolioId, UUID ownerId) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Portfolio owner is required");
        }
        portfolioRepository.findByIdAndOwnerId(portfolioId, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        return positionRepository.findAllByPortfolioAndOwner(portfolioId, ownerId);
    }

    private String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Investment transaction event field '" + field + "' is required");
        }
        return value.asString();
    }
}
