package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.instrument.InstrumentObservationService;
import com.bracco.ledgerflow.instrument.PersonalInstrumentNameService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds a read-only view of current positions using the requested price observations. */
@Service
public class PortfolioPositionViewService {
    private final InvestmentPositionProjectionService positions;
    private final PersonalInstrumentNameService names;
    private final InstrumentObservationService observations;
    private final PortfolioValuationService valuations;

    public PortfolioPositionViewService(InvestmentPositionProjectionService positions,
            PersonalInstrumentNameService names, InstrumentObservationService observations,
            PortfolioValuationService valuations) {
        this.positions = positions;
        this.names = names;
        this.observations = observations;
        this.valuations = valuations;
    }

    @Transactional(readOnly = true)
    public List<PortfolioPositionResponse> getPositions(UUID portfolioId, UUID ownerId, LocalDate asOf,
            ValuationPriceSelection.Policy policy) {
        var current = positions.getPositions(portfolioId, ownerId);
        var instrumentIds = current.stream().map(position -> position.getInstrument().getId()).toList();
        var portfolioAliases = observations.aliasesForPortfolio(portfolioId, instrumentIds);
        var personalNames = names.forInstruments(ownerId, instrumentIds);
        return current.stream().map(position -> {
            UUID instrumentId = position.getInstrument().getId();
            String alias = portfolioAliases.getOrDefault(instrumentId, personalNames.get(instrumentId));
            return PortfolioPositionResponse.from(position, alias, valuations.calculate(position, asOf, policy));
        }).toList();
    }
}
