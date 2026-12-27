package com.bracco.ledgerflow.instrument;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstrumentPriceRepository extends JpaRepository<InstrumentPrice, UUID> {

    boolean existsByInstrumentId(UUID instrumentId);

    boolean existsByInstrumentIdAndSourceAndEffectiveAt(
            UUID instrumentId, String source, Instant effectiveAt);

    boolean existsByInstrumentIdAndSourceStartingWithAndEffectiveAtAndPrice(
            UUID instrumentId, String sourcePrefix, Instant effectiveAt, java.math.BigDecimal price);

    @EntityGraph(attributePaths = "instrument")
    Optional<InstrumentPrice> findTopByInstrumentIdOrderByEffectiveAtDescRecordedAtDesc(UUID instrumentId);

    @EntityGraph(attributePaths = "instrument")
    Page<InstrumentPrice> findAllByInstrumentIdOrderByEffectiveAtDescRecordedAtDesc(
            UUID instrumentId, Pageable pageable);
}
