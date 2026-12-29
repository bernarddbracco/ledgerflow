package com.bracco.ledgerflow.marketdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "market_data_instrument_identifiers")
public class MarketDataInstrumentIdentifier {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false)
    private MarketDataInstrument instrument;

    @Column(name = "provider_code", nullable = false, length = 50)
    private String providerCode;

    @Column(name = "identifier_type", nullable = false, length = 40)
    private String identifierType;

    @Column(name = "external_identifier", nullable = false, length = 200)
    private String externalIdentifier;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected MarketDataInstrumentIdentifier() {}

    public MarketDataInstrumentIdentifier(MarketDataInstrument instrument, String providerCode,
            String identifierType, String externalIdentifier, LocalDate validFrom, LocalDate validTo) {
        this.id = UUID.randomUUID();
        this.instrument = instrument;
        this.providerCode = providerCode;
        this.identifierType = identifierType;
        this.externalIdentifier = externalIdentifier;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public MarketDataInstrument getInstrument() { return instrument; }
    public String getProviderCode() { return providerCode; }
    public String getIdentifierType() { return identifierType; }
    public String getExternalIdentifier() { return externalIdentifier; }
}
