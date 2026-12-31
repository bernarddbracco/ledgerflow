package com.bracco.ledgerflow.investment;

/** Lot-selection policies supported by investment transaction accounting. */
public enum LotAllocationMethod {
    FIFO,
    LIFO,
    LOWEST_TAX,
    MANUAL
}
