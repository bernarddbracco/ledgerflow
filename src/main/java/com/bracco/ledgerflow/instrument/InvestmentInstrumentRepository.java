package com.bracco.ledgerflow.instrument;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvestmentInstrumentRepository extends JpaRepository<InvestmentInstrument, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select instrument from InvestmentInstrument instrument where instrument.id = :id")
    Optional<InvestmentInstrument> findByIdForUpdate(@Param("id") UUID id);

    boolean existsByNormalizedCode(String normalizedCode);

    Optional<InvestmentInstrument> findByNormalizedCode(String normalizedCode);

    boolean existsByIsin(String isin);

    @Query("""
            select instrument
            from InvestmentInstrument instrument
            where instrument.status = :status
              and (:assetClass is null or instrument.assetClass = :assetClass)
              and (:search is null
                   or lower(instrument.code) like lower(concat('%', :search, '%'))
                   or lower(instrument.name) like lower(concat('%', :search, '%'))
                   or lower(coalesce(instrument.issuer, '')) like lower(concat('%', :search, '%')))
            order by instrument.name asc
            """)
    List<InvestmentInstrument> search(
            @Param("status") InstrumentStatus status,
            @Param("assetClass") AssetClass assetClass,
            @Param("search") String search
    );
}
