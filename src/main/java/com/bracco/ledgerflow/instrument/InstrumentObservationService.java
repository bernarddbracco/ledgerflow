package com.bracco.ledgerflow.instrument;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import com.bracco.ledgerflow.portfolio.PortfolioSnapshotPriceInvalidationService;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/** Persistence operations for portfolio labels and individual price observations. */
@Service
public class InstrumentObservationService {

    private final PortfolioInstrumentAliasRepository aliases;
    private final UserInstrumentPriceRepository prices;
    private final PortfolioSnapshotPriceInvalidationService snapshotInvalidations;

    @Autowired
    public InstrumentObservationService(PortfolioInstrumentAliasRepository aliases, UserInstrumentPriceRepository prices,
            PortfolioSnapshotPriceInvalidationService snapshotInvalidations) {
        this.aliases = aliases;
        this.prices = prices;
        this.snapshotInvalidations = snapshotInvalidations;
    }

    public InstrumentObservationService(PortfolioInstrumentAliasRepository aliases, UserInstrumentPriceRepository prices) {
        this(aliases, prices, null);
    }

    @Transactional
    public PortfolioInstrumentAlias nameForPortfolio(UUID portfolioId, UUID instrumentId, String alias) {
        Instant now = Instant.now();
        var entry = aliases.findByPortfolioIdAndInstrumentId(portfolioId, instrumentId)
                .orElseGet(() -> new PortfolioInstrumentAlias(portfolioId, instrumentId, alias, now));
        entry.rename(alias, now);
        return aliases.saveAndFlush(entry);
    }

    @Transactional(readOnly = true)
    public java.util.Optional<PortfolioInstrumentAlias> aliasForPortfolio(UUID portfolioId, UUID instrumentId) {
        return aliases.findByPortfolioIdAndInstrumentId(portfolioId, instrumentId);
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> aliasesForPortfolio(UUID portfolioId, Collection<UUID> instrumentIds) {
        if (instrumentIds.isEmpty()) return Map.of();
        return aliases.findAllByPortfolioIdAndInstrumentIdIn(portfolioId, List.copyOf(instrumentIds)).stream()
                .collect(Collectors.toMap(PortfolioInstrumentAlias::getInstrumentId, PortfolioInstrumentAlias::getAlias));
    }

    @Transactional
    public void removeAlias(UUID portfolioId, UUID instrumentId) {
        aliases.findByPortfolioIdAndInstrumentId(portfolioId, instrumentId).ifPresent(aliases::delete);
    }

    @Transactional
    public UserInstrumentPrice recordManualPrice(UUID userId, UUID instrumentId, BigDecimal price,
            String currency, LocalDate referenceDate, String reason) {
        String normalizedCurrency = currency.trim().toUpperCase(Locale.ROOT);
        Instant now = Instant.now();
        var observation = new UserInstrumentPrice(userId, instrumentId, price, normalizedCurrency,
                PriceType.MANUAL, referenceDate, now, "MANUAL", reason);
        prices.findByUserIdAndInstrumentIdAndCurrencyAndPriceTypeAndReferenceDateAndSupersededAtIsNull(
                userId, instrumentId, normalizedCurrency, PriceType.MANUAL, referenceDate)
                .ifPresent(previous -> {
                    previous.supersede(now);
                    prices.saveAndFlush(previous);
                });
        UserInstrumentPrice saved = prices.saveAndFlush(observation);
        if (snapshotInvalidations != null) {
            String invalidationReason = "Personal historical price changed: " + reason.trim();
            if (invalidationReason.length() > 500) invalidationReason = invalidationReason.substring(0, 500);
            snapshotInvalidations.markPriceChanged(instrumentId, referenceDate, saved.getId(), "PERSONAL",
                    invalidationReason, userId);
        }
        return saved;
    }
}
