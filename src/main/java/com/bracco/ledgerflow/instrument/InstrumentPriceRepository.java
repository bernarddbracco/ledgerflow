package com.bracco.ledgerflow.instrument;

import java.time.Instant;
import java.util.Optional;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InstrumentPriceRepository extends JpaRepository<InstrumentPrice, UUID> {

    boolean existsByInstrumentId(UUID instrumentId);

    Optional<InstrumentPrice> findFirstByInstrumentIdAndStatusAndOriginInAndEffectiveAtLessThanEqualOrderByEffectiveAtDescRecordedAtDesc(
            UUID instrumentId, InstrumentPriceStatus status, Collection<PriceOrigin> origins, Instant effectiveAt);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM instrument_prices
                WHERE instrument_id = :instrumentId
                  AND status = 'ACTIVE'
                  AND (effective_at AT TIME ZONE 'America/Sao_Paulo')::date =
                      ((CAST(:effectiveAt AS timestamptz) AT TIME ZONE 'America/Sao_Paulo')::date)
            )
            """, nativeQuery = true)
    boolean existsActivePriceForInstrumentOnMarketDate(
            @Param("instrumentId") UUID instrumentId,
            @Param("effectiveAt") Instant effectiveAt);

    boolean existsByInstrumentIdAndSourceStartingWithAndEffectiveAtAndPrice(
            UUID instrumentId, String sourcePrefix, Instant effectiveAt, java.math.BigDecimal price);

    @Query(value = """
            SELECT *
            FROM public.instrument_prices
            WHERE instrument_id = :instrumentId
              AND status = 'ACTIVE'
              AND (effective_at AT TIME ZONE 'America/Sao_Paulo')::date =
                  ((CAST(:effectiveAt AS timestamptz) AT TIME ZONE 'America/Sao_Paulo')::date)
            ORDER BY recorded_at DESC, id DESC
            LIMIT 1
            FOR UPDATE
            """, nativeQuery = true)
    Optional<InstrumentPrice> findActiveForInstrumentAndMarketDateForUpdate(
            @Param("instrumentId") UUID instrumentId,
            @Param("effectiveAt") Instant effectiveAt);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "instrument")
    @Query("""
            select price
            from InstrumentPrice price
            where price.id = :priceId and price.instrument.id = :instrumentId
            """)
    Optional<InstrumentPrice> findByIdAndInstrumentIdForUpdate(
            @Param("priceId") UUID priceId,
            @Param("instrumentId") UUID instrumentId);

    boolean existsByIdAndInstrumentId(UUID id, UUID instrumentId);

    @EntityGraph(attributePaths = "instrument")
    Optional<InstrumentPrice> findTopByInstrumentIdAndStatusOrderByEffectiveAtDescRecordedAtDesc(
            UUID instrumentId, InstrumentPriceStatus status);

    @EntityGraph(attributePaths = "instrument")
    Optional<InstrumentPrice> findTopByInstrumentIdOrderByEffectiveAtDescRecordedAtDesc(UUID instrumentId);

    @EntityGraph(attributePaths = "instrument")
    Page<InstrumentPrice> findAllByInstrumentIdOrderByEffectiveAtDescRecordedAtDesc(
            UUID instrumentId, Pageable pageable);
}
