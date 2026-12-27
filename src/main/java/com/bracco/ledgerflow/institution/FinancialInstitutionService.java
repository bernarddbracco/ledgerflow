package com.bracco.ledgerflow.institution;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FinancialInstitutionService {
    private final FinancialInstitutionRepository repository;

    public FinancialInstitutionService(FinancialInstitutionRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<FinancialInstitution> list(String query) {
        List<FinancialInstitution> institutions = repository.findAllByActiveTrueOrderByShortNameAsc();
        if (query == null || query.isBlank()) return institutions;
        String normalized = query.trim().toLowerCase(java.util.Locale.ROOT);
        return institutions.stream().filter(item ->
                item.getName().toLowerCase(java.util.Locale.ROOT).contains(normalized)
                || item.getShortName().toLowerCase(java.util.Locale.ROOT).contains(normalized)
                || (item.getCompeCode() != null && item.getCompeCode().contains(normalized))
                || item.getIspb().contains(normalized)).toList();
    }
}
