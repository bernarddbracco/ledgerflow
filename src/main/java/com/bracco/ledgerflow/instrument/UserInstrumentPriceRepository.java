package com.bracco.ledgerflow.instrument;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserInstrumentPriceRepository extends JpaRepository<UserInstrumentPrice, UUID> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<UserInstrumentPrice> findByUserIdAndInstrumentIdAndCurrencyAndPriceTypeAndReferenceDateAndSupersededAtIsNull(
            UUID userId, UUID instrumentId, String currency, PriceType priceType, LocalDate referenceDate);

    Optional<UserInstrumentPrice> findFirstByUserIdAndInstrumentIdAndCurrencyAndPriceTypeAndReferenceDateLessThanEqualAndSupersededAtIsNullOrderByReferenceDateDescRecordedAtDesc(
            UUID userId, UUID instrumentId, String currency, PriceType priceType, LocalDate referenceDate);

    List<UserInstrumentPrice> findByUserIdAndInstrumentIdAndReferenceDateLessThanEqualOrderByReferenceDateDesc(
            UUID userId, UUID instrumentId, LocalDate referenceDate);
}
