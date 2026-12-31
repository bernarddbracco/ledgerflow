package com.bracco.ledgerflow.portfolio;

import java.time.LocalDate;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortfolioPositionSnapshotRepository extends JpaRepository<PortfolioPositionSnapshot, UUID> {
    Optional<PortfolioPositionSnapshot> findByPortfolioIdAndInstrumentIdAndReferenceDate(
            UUID portfolioId, UUID instrumentId, LocalDate referenceDate);

    List<PortfolioPositionSnapshot> findAllByPortfolioIdAndReferenceDateBetweenOrderByReferenceDateAscInstrumentIdAsc(
            UUID portfolioId, LocalDate fromDate, LocalDate toDate);
}
