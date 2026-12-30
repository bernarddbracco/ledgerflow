package com.bracco.ledgerflow.issuer;

import com.bracco.ledgerflow.issuer.dto.CreateIssuerRequest;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IssuerService {
    private final IssuerRepository repository;

    public IssuerService(IssuerRepository repository) { this.repository = repository; }

    @Transactional(readOnly = true)
    public List<Issuer> search(String query) {
        return query == null || query.isBlank()
                ? repository.findAllByOrderByNameAsc()
                : repository.findByNameContainingIgnoreCaseOrderByNameAsc(query.trim());
    }

    @Transactional
    public Issuer create(CreateIssuerRequest request) {
        String normalizedName = request.name().trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        if (repository.findByCode(request.code().trim().toUpperCase(Locale.ROOT)).isPresent()
                || repository.findByNormalizedName(normalizedName).isPresent()) {
            throw new DataIntegrityViolationException("An issuer with this code or name already exists. Search and select the existing issuer.");
        }
        return repository.saveAndFlush(new Issuer(request.code(), request.name(), request.federal(), request.countryCode()));
    }
}