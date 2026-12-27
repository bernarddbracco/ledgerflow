package com.bracco.ledgerflow.investment;

import java.util.UUID;

public class InvestmentLotNotFoundException extends RuntimeException {
    public InvestmentLotNotFoundException(UUID lotId) {
        super("Investment lot not found: " + lotId);
    }
}
