package com.bracco.ledgerflow.smartimport;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SmartImportJobRepository extends JpaRepository<SmartImportJob, UUID> {

    List<SmartImportJob> findTop25ByOwner_IdAndPortfolio_IdOrderByCreatedAtDesc(
            UUID ownerId, UUID portfolioId);

    Optional<SmartImportJob> findByIdAndOwner_Id(UUID id, UUID ownerId);
}
