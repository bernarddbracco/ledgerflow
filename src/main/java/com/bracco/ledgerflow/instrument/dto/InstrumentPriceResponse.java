package com.bracco.ledgerflow.instrument.dto;

import com.bracco.ledgerflow.instrument.InstrumentPrice;
import com.bracco.ledgerflow.instrument.PriceOrigin;
import com.bracco.ledgerflow.instrument.PriceType;
import com.bracco.ledgerflow.instrument.InstrumentPriceStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record InstrumentPriceResponse(
        UUID id,
        UUID instrumentId,
        InstrumentPriceStatus status,
        UUID supersededByPriceId,
        String instrumentCode,
        String instrumentName,
        BigDecimal price,
        String currency,
        String source,
        PriceOrigin origin,
        PriceType priceType,
        String providerReference,
        String methodology,
        String manualReason,
        Instant effectiveAt,
        Instant observedAt,
        Instant recordedAt
) {

    public static InstrumentPriceResponse from(InstrumentPrice price) {
        return new InstrumentPriceResponse(
                price.getId(),
                price.getInstrument().getId(),
                price.getStatus(),
                price.getSupersededByPriceId(),
                price.getInstrument().getCode(),
                price.getInstrument().getName(),
                price.getPrice(),
                price.getCurrency(),
                price.getSource(),
                price.getOrigin(),
                price.getPriceType(),
                price.getProviderReference(),
                price.getMethodology(),
                price.getManualReason(),
                price.getEffectiveAt(),
                price.getObservedAt(),
                price.getRecordedAt()
        );
    }
}
