package com.bracco.ledgerflow.instrument;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Persistence operations for portfolio labels and individual price observations. */
@Service
public class InstrumentObservationService {

    private final PortfolioInstrumentAliasRepository aliases;
    private final UserInstrumentPriceRepository prices;

    public InstrumentObservationService(PortfolioInstrumentAliasRepository aliases, UserInstrumentPriceRepository prices) {
        this.aliases = aliases;
        this.prices = prices;
    }

    @Transactional
    public PortfolioInstrumentAlias nameForPortfolio(UUID portfolioId, UUID instrumentId, String alias) {
        Instant now = Instant.now();
        var entry = aliases.findByPortfolioIdAndInstrumentId(portfolioId, instrumentId)
                .orElseGet(() -> new PortfolioInstrumentAlias(portfolioId, instrumentId, alias, now));
        entry.rename(alias, now);
        return aliases.saveAndFlush(entry);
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
        return prices.saveAndFlush(observation);
    }
}
