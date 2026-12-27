package com.bracco.ledgerflow.instrument;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserInstrumentPriceRepository extends JpaRepository<UserInstrumentPrice, UUID> {
    List<UserInstrumentPrice> findByUserIdAndInstrumentIdAndReferenceDateLessThanEqualOrderByReferenceDateDesc(
            UUID userId, UUID instrumentId, LocalDate referenceDate);
}
