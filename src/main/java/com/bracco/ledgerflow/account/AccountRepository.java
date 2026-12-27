
package com.bracco.ledgerflow.account;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    @EntityGraph(attributePaths = {"institution"})
    Optional<Account> findByIdAndOwnerId(UUID id, UUID ownerId);

    @EntityGraph(attributePaths = {"institution"})
    List<Account> findAllByOwnerId(UUID ownerId);

    boolean existsByAccountNumberAndOwnerId(
            String accountNumber,
            UUID ownerId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT a
        FROM Account a
        WHERE a.id = :id
        AND a.owner.id = :ownerId
    """)
    @EntityGraph(attributePaths = {"institution"})
    Optional<Account> findByIdAndOwnerIdForUpdate(
            @Param("id") UUID id,
            @Param("ownerId") UUID ownerId
    );
}
