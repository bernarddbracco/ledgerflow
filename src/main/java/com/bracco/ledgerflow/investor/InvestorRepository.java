package com.bracco.ledgerflow.investor;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvestorRepository extends JpaRepository<Investor, UUID> {

    boolean existsByOwnerIdAndNormalizedName(UUID ownerId, String normalizedName);

    boolean existsByOwnerIdAndDocumentNumber(UUID ownerId, String documentNumber);

    Optional<Investor> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select investor from Investor investor where investor.id = :id and investor.owner.id = :ownerId")
    Optional<Investor> findByIdAndOwnerIdForUpdate(
            @Param("id") UUID id,
            @Param("ownerId") UUID ownerId
    );

    List<Investor> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    List<Investor> findAllByOwnerIdAndStatusOrderByCreatedAtDesc(UUID ownerId, InvestorStatus status);
}
