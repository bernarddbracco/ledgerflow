package com.bracco.ledgerflow.instrument;

/** Describes the economic meaning of a price observation. */
public enum PriceType {
    MANUAL,
    CLOSE,
    NAV,
    INDICATIVE,
    BID,
    ASK,
    MARK_TO_MARKET,
    MODEL
}
