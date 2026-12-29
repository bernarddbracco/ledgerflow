package com.bracco.ledgerflow.marketdata.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketDataInstrumentIdentifierRepository extends JpaRepository<MarketDataInstrumentIdentifier, UUID> {
    Optional<MarketDataInstrumentIdentifier> findByProviderCodeAndIdentifierTypeAndExternalIdentifier(
            String providerCode, String identifierType, String externalIdentifier);
    Optional<MarketDataInstrumentIdentifier> findFirstByInstrument_IdAndProviderCode(
            java.util.UUID instrumentId, String providerCode);
}
