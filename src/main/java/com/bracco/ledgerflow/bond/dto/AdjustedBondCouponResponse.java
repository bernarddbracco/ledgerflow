package com.bracco.ledgerflow.bond.dto;
import java.time.LocalDate;
import java.util.UUID;
public record AdjustedBondCouponResponse(UUID id, int couponNumber, LocalDate contractualPaymentDate,
        LocalDate adjustedPaymentDate, String countryCode, String calendarId, String businessDayConvention) {}
