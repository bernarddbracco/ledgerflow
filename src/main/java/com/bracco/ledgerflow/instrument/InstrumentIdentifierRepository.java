package com.bracco.ledgerflow.instrument;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstrumentIdentifierRepository extends JpaRepository<InstrumentIdentifier, UUID> {
    Optional<InstrumentIdentifier> findByKindAndNormalizedValue(InstrumentIdentifier.Kind kind, String normalizedValue);
    Optional<InstrumentIdentifier> findByInstrumentIdAndKind(UUID instrumentId, InstrumentIdentifier.Kind kind);
}
