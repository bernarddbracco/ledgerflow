package com.bracco.ledgerflow.institution;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FinancialInstitutionRepository extends JpaRepository<FinancialInstitution, UUID> {
    List<FinancialInstitution> findAllByActiveTrueOrderByShortNameAsc();
    Optional<FinancialInstitution> findByCatalogKey(String catalogKey);
    Optional<FinancialInstitution> findByIdAndActiveTrue(UUID id);
}
