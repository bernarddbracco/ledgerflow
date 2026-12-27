package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.instrument.PortfolioInstrumentAliasRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds a read-only view of current positions using the requested price observations. */
@Service
public class PortfolioPositionViewService {
    private final InvestmentPositionProjectionService positions;
    private final PortfolioInstrumentAliasRepository aliases;
    private final PortfolioValuationService valuations;

    public PortfolioPositionViewService(InvestmentPositionProjectionService positions,
            PortfolioInstrumentAliasRepository aliases, PortfolioValuationService valuations) {
        this.positions = positions;
        this.aliases = aliases;
        this.valuations = valuations;
    }

    @Transactional(readOnly = true)
    public List<PortfolioPositionResponse> getPositions(UUID portfolioId, UUID ownerId, LocalDate asOf,
            ValuationPriceSelection.Policy policy) {
        return positions.getPositions(portfolioId, ownerId).stream().map(position -> {
            String alias = aliases.findByPortfolioIdAndInstrumentId(portfolioId, position.getInstrument().getId())
                    .map(entry -> entry.getAlias()).orElse(null);
            return PortfolioPositionResponse.from(position, alias, valuations.calculate(position, asOf, policy));
        }).toList();
    }
}
