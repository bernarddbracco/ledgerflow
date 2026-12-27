package com.bracco.ledgerflow.portfolio;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortfolioRepository extends JpaRepository<Portfolio, UUID> {

    boolean existsByOwnerIdAndNormalizedName(UUID ownerId, String normalizedName);

    Optional<Portfolio> findByIdAndOwnerId(UUID id, UUID ownerId);

    List<Portfolio> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
}
