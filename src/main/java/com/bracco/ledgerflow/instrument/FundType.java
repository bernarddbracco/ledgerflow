package com.bracco.ledgerflow.instrument;

/**
 * Economic classification of a fund. This is descriptive metadata for future
 * tax rules; it is not itself a tax calculation or a legal tax determination.
 */
public enum FundType {
    EQUITY,
    FIXED_INCOME,
    MULTIMARKET,
    FOREIGN_EXCHANGE,
    INDEX,
    REAL_ESTATE,
    COMMODITIES,
    OTHER
}
