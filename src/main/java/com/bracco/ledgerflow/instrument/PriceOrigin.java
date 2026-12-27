package com.bracco.ledgerflow.instrument;

/** Identifies how a price entered the platform. */
public enum PriceOrigin {
    MANUAL,
    OFFICIAL_PROVIDER,
    LICENSED_PROVIDER,
    CALCULATED
}
