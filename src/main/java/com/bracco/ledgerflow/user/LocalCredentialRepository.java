
package com.bracco.ledgerflow.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface LocalCredentialRepository
        extends JpaRepository<LocalCredential, UUID> {

    Optional<LocalCredential> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<LocalCredential> findByUserId(UUID userId);
}
