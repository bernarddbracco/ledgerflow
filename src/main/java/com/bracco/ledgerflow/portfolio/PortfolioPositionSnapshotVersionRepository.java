package com.bracco.ledgerflow.portfolio;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortfolioPositionSnapshotVersionRepository
        extends JpaRepository<PortfolioPositionSnapshotVersion, UUID> {

    Optional<PortfolioPositionSnapshotVersion>
            findTopByPortfolioIdAndInstrumentIdAndReferenceDateOrderByVersionNumberDesc(
                    UUID portfolioId, UUID instrumentId, LocalDate referenceDate);

    List<PortfolioPositionSnapshotVersion>
            findAllByPortfolioIdAndInstrumentIdAndReferenceDateOrderByVersionNumberAsc(
                    UUID portfolioId, UUID instrumentId, LocalDate referenceDate);
}
