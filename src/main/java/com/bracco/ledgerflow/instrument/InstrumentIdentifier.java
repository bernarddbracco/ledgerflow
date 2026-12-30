package com.bracco.ledgerflow.instrument;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "instrument_identifiers", uniqueConstraints = @UniqueConstraint(
        name = "uk_instrument_identifier", columnNames = {"kind", "normalized_value"}))
public class InstrumentIdentifier {

    public enum Kind { CODE, ISIN, SELIC_CODE, MARKET_DATA, CVM_FUND_REGISTRATION, CVM_CLASS_REGISTRATION, CVM_SUBCLASS }

    @Id
    private UUID id = UuidCreator.getTimeOrderedEpoch();
    @Column(name = "instrument_id", nullable = false, updatable = false)
    private UUID instrumentId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, updatable = false)
    private Kind kind;
    @Column(name = "normalized_value", nullable = false, length = 200, updatable = false)
    private String normalizedValue;

    protected InstrumentIdentifier() {}

    public InstrumentIdentifier(UUID instrumentId, Kind kind, String normalizedValue) {
        this.instrumentId = Objects.requireNonNull(instrumentId);
        this.kind = Objects.requireNonNull(kind);
        this.normalizedValue = Objects.requireNonNull(normalizedValue);
    }

    public UUID getId() { return id; }
    public UUID getInstrumentId() { return instrumentId; }
    public Kind getKind() { return kind; }
    public String getNormalizedValue() { return normalizedValue; }
}
