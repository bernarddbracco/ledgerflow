package com.bracco.ledgerflow.bond;

import java.time.LocalDate;

public class BondNotFoundException extends RuntimeException {
    public BondNotFoundException(String code, LocalDate maturityDate) {
        super("Bond not found: " + code + " with maturity date " + maturityDate);
    }
}
