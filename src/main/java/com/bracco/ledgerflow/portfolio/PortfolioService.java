package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.user.User;
import com.bracco.ledgerflow.investor.Investor;
import com.bracco.ledgerflow.investor.InvestorArchivedException;
import com.bracco.ledgerflow.investor.InvestorNotFoundException;
import com.bracco.ledgerflow.investor.InvestorRepository;
import com.bracco.ledgerflow.investor.InvestorStatus;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PortfolioService {

    private final PortfolioRepository portfolioRepository;
    private final InvestorRepository investorRepository;

    public PortfolioService(PortfolioRepository portfolioRepository, InvestorRepository investorRepository) {
        this.portfolioRepository = portfolioRepository;
        this.investorRepository = investorRepository;
    }

    @Transactional
    public Portfolio create(String name, String description, String baseCurrency, User owner) {
        return create(name, description, baseCurrency, "BR", null, owner);
    }

    @Transactional
    public Portfolio create(String name, String description, String baseCurrency, UUID investorId, User owner) {
        return create(name, description, baseCurrency, "BR", investorId, owner);
    }

    @Transactional
    public Portfolio create(
            String name, String description, String baseCurrency, String countryCode, UUID investorId, User owner) {
        requireOwner(owner);
        String normalizedName = normalizeName(name);
        String normalizedCurrency = normalizeCurrency(baseCurrency);
        String normalizedCountry = normalizeCountryCode(countryCode);

        Investor investor = requireActiveInvestor(investorId, owner.getId());

        String normalizedKey = normalizedKey(normalizedName);
        if (portfolioRepository.existsByOwnerIdAndNormalizedName(owner.getId(), normalizedKey)) {
            throw new PortfolioAlreadyExistsException(normalizedName);
        }

        try {
            return portfolioRepository.saveAndFlush(
                    new Portfolio(normalizedName, normalizedKey, normalizeDescription(description), normalizedCurrency, normalizedCountry, owner, investor));
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uk_portfolios_owner_name")) {
                throw new PortfolioAlreadyExistsException(normalizedName);
            }
            throw exception;
        }
    }

    @Transactional
    public Portfolio updateCountryCode(UUID id, String countryCode, UUID ownerId) {
        Portfolio portfolio = getById(id, ownerId);
        portfolio.updateCountryCode(normalizeCountryCode(countryCode));
        return portfolioRepository.saveAndFlush(portfolio);
    }

    @Transactional(readOnly = true)
    public List<Portfolio> getAll(UUID ownerId) {
        requireOwnerId(ownerId);
        return portfolioRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId);
    }

    @Transactional(readOnly = true)
    public Portfolio getById(UUID id, UUID ownerId) {
        requireOwnerId(ownerId);
        return portfolioRepository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new PortfolioNotFoundException(id));
    }

    @Transactional
    public Portfolio update(
            UUID id, String name, String description, String baseCurrency,
            String countryCode, UUID investorId, UUID ownerId) {
        Portfolio portfolio = getById(id, ownerId);
        String normalizedName = normalizeName(name);
        String normalizedKey = normalizedKey(normalizedName);
        if (!portfolio.getNormalizedName().equals(normalizedKey)
                && portfolioRepository.existsByOwnerIdAndNormalizedName(ownerId, normalizedKey)) {
            throw new PortfolioAlreadyExistsException(normalizedName);
        }
        Investor investor = requireActiveInvestor(investorId, ownerId);
        try {
            portfolio.updateDetails(
                    normalizedName, normalizedKey, normalizeDescription(description),
                    normalizeCurrency(baseCurrency), normalizeCountryCode(countryCode), investor);
            return portfolioRepository.saveAndFlush(portfolio);
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uk_portfolios_owner_name")) {
                throw new PortfolioAlreadyExistsException(normalizedName);
            }
            throw exception;
        }
    }

    private Investor requireActiveInvestor(UUID investorId, UUID ownerId) {
        if (investorId == null) {
            throw new IllegalArgumentException("Investor is required");
        }
        Investor investor = investorRepository.findByIdAndOwnerId(investorId, ownerId)
                .orElseThrow(() -> new InvestorNotFoundException(investorId));
        if (investor.getStatus() != InvestorStatus.ACTIVE) {
            throw new InvestorArchivedException();
        }
        return investor;
    }

    @Transactional
    public Portfolio archive(UUID id, UUID ownerId) {
        Portfolio portfolio = getById(id, ownerId);
        portfolio.archive();
        return portfolio;
    }

    private void requireOwner(User owner) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Portfolio owner is required");
        }
    }

    private void requireOwnerId(UUID ownerId) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Portfolio owner is required");
        }
    }

    private String normalizeName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Portfolio name is required");
        }
        String normalized = name.trim();
        if (normalized.length() > 120) {
            throw new IllegalArgumentException("Portfolio name cannot exceed 120 characters");
        }
        return normalized;
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String normalized = description.trim();
        if (normalized.length() > 500) {
            throw new IllegalArgumentException("Portfolio description cannot exceed 500 characters");
        }
        return normalized;
    }

    private String normalizedKey(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private String normalizeCountryCode(String countryCode) {
        if (countryCode == null || !countryCode.trim().matches("[A-Za-z]{2}")) throw new IllegalArgumentException("Portfolio country must be a 2-letter ISO 3166-1 alpha-2 code");
        return countryCode.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeCurrency(String currency) {
        String normalized = currency == null || currency.isBlank()
                ? "BRL" : currency.trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(normalized);
            return normalized;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported ISO 4217 currency: " + normalized);
        }
    }

    private boolean hasConstraint(Throwable exception, String constraintName) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null && cause.getMessage().contains(constraintName)) {
                return true;
            }
        }
        return false;
    }
}
