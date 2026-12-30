package com.bracco.ledgerflow.issuer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IssuerRepository extends JpaRepository<Issuer, UUID> {
    List<Issuer> findAllByOrderByNameAsc();
    List<Issuer> findByNameContainingIgnoreCaseOrderByNameAsc(String name);
    Optional<Issuer> findByCode(String code);
    Optional<Issuer> findByNormalizedName(String normalizedName);
}