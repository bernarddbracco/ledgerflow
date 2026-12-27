package com.bracco.ledgerflow.portfolio;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface PortfolioRepository extends JpaRepository<Portfolio, UUID> {

    boolean existsByOwnerIdAndNormalizedName(UUID ownerId, String normalizedName);

    @EntityGraph(attributePaths = "investor")
    Optional<Portfolio> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select portfolio from Portfolio portfolio where portfolio.id = :id and portfolio.owner.id = :ownerId")
    Optional<Portfolio> findByIdAndOwnerIdForUpdate(
            @Param("id") UUID id,
            @Param("ownerId") UUID ownerId
    );

    @EntityGraph(attributePaths = "investor")
    List<Portfolio> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
}
