package com.bracco.ledgerflow.instrument;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortfolioInstrumentAliasRepository extends JpaRepository<PortfolioInstrumentAlias, UUID> {
    Optional<PortfolioInstrumentAlias> findByPortfolioIdAndInstrumentId(UUID portfolioId, UUID instrumentId);

    List<PortfolioInstrumentAlias> findAllByPortfolioIdAndInstrumentIdIn(UUID portfolioId, List<UUID> instrumentIds);
}
