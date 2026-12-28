package com.bracco.ledgerflow.bond;

import java.util.UUID;

public class BondCouponNotFoundException extends RuntimeException {
    public BondCouponNotFoundException(UUID couponId) {
        super("Bond coupon not found: " + couponId);
    }
}
