package com.bracco.ledgerflow.instrument;

/**
 * A valid provider price event that cannot yet be safely mapped to a Core instrument.
 * The Kafka consumer quarantines these events instead of marking them as processed.
 */
public final class UnmappedMarketDataInstrumentException extends RuntimeException {
    private final String providerCode;
    private final String providerIdentifier;
    private final String canonicalKey;
    private final String reasonCode;

    public UnmappedMarketDataInstrumentException(
            String providerCode,
            String providerIdentifier,
            String canonicalKey,
            String reasonCode) {
        super("Market-data instrument is not safely mapped: " + providerCode + ":" + providerIdentifier
                + " (" + reasonCode + ")");
        this.providerCode = providerCode;
        this.providerIdentifier = providerIdentifier;
        this.canonicalKey = canonicalKey;
        this.reasonCode = reasonCode;
    }

    public String getProviderCode() { return providerCode; }
    public String getProviderIdentifier() { return providerIdentifier; }
    public String getCanonicalKey() { return canonicalKey; }
    public String getReasonCode() { return reasonCode; }
}
