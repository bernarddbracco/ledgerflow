package com.bracco.ledgerflow.marketdata.domain;

import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MarketDataCatalogService {
    private final MarketDataProviderRepository providers;
    private final MarketDataInstrumentRepository instruments;
    private final MarketDataInstrumentIdentifierRepository identifiers;

    public MarketDataCatalogService(MarketDataProviderRepository providers,
            MarketDataInstrumentRepository instruments,
            MarketDataInstrumentIdentifierRepository identifiers) {
        this.providers = providers;
        this.instruments = instruments;
        this.identifiers = identifiers;
    }

    @Transactional
    public MarketDataInstrument resolveInstrument(String canonicalKey, String instrumentType, String name,
            String currency, String isin, String providerCode, String identifierType, String externalIdentifier,
            LocalDate validFrom, LocalDate validTo) {
        var provider = providers.findById(providerCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown market-data provider: " + providerCode));
        if (!provider.isEnabled()) {
            throw new IllegalStateException("Market-data provider is disabled: " + providerCode);
        }
        var existingIdentifier = identifiers.findByProviderCodeAndIdentifierTypeAndExternalIdentifier(
                providerCode, identifierType, externalIdentifier);
        if (existingIdentifier.isPresent()) {
            MarketDataInstrument instrument = existingIdentifier.get().getInstrument();
            if (!instrument.getCanonicalKey().equals(canonicalKey)) {
                throw new IllegalStateException("Provider identifier is already mapped to another canonical instrument");
            }
            return instrument;
        }

        MarketDataInstrument instrument = instruments.findByCanonicalKey(canonicalKey)
                .orElseGet(() -> instruments.save(new MarketDataInstrument(
                        canonicalKey, instrumentType, name, currency, isin)));
        identifiers.save(new MarketDataInstrumentIdentifier(
                instrument, providerCode, identifierType, externalIdentifier, validFrom, validTo));
        return instrument;
    }
}
