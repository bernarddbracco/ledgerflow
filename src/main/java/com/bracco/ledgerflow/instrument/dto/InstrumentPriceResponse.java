package com.bracco.ledgerflow.instrument.dto;

import com.bracco.ledgerflow.instrument.InstrumentPrice;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record InstrumentPriceResponse(
        UUID id,
        UUID instrumentId,
        String instrumentCode,
        String instrumentName,
        BigDecimal price,
        String currency,
        String source,
        Instant effectiveAt,
        Instant recordedAt
) {

    public static InstrumentPriceResponse from(InstrumentPrice price) {
        return new InstrumentPriceResponse(
                price.getId(),
                price.getInstrument().getId(),
                price.getInstrument().getCode(),
                price.getInstrument().getName(),
                price.getPrice(),
                price.getCurrency(),
                price.getSource(),
                price.getEffectiveAt(),
                price.getRecordedAt()
        );
    }
}
