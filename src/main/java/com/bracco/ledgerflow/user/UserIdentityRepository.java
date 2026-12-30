
package com.bracco.ledgerflow.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserIdentityRepository
        extends JpaRepository<UserIdentity, UUID> {

    Optional<UserIdentity> findByProviderAndIssuerAndSubject(
            String provider,
            String issuer,
            String subject
    );
}
