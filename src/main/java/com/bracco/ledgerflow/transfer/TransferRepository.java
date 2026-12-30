package com.bracco.ledgerflow.transfer;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {
    @EntityGraph(attributePaths = {"sourceAccount", "destinationAccount"})
    Optional<Transfer> findByOwnerIdAndIdempotencyKey(UUID ownerId, String idempotencyKey);

    @EntityGraph(attributePaths = {"sourceAccount", "destinationAccount"})
    Page<Transfer> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId, Pageable pageable);
}
