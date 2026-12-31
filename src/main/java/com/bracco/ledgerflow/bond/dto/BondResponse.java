package com.bracco.ledgerflow.bond.dto;

import com.bracco.ledgerflow.instrument.dto.InstrumentResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record BondResponse(
        InstrumentResponse instrument, String indexer, BigDecimal contractedRate,
        String contractedRateUnit, LocalDate issueDate, LocalDate accrualStartDate,
        LocalDate maturityDate, Integer couponPaymentsPerYear, BigDecimal preFixedRatePercent,
        String yieldDayBasis, String yieldRateConvention, String dayCountConvention,
        String amortizationType, String amortizationBasis, String businessDayConvention,
        String issuerCountryCode, String bondCategory, String brazilianTaxIncentive,
        List<BondCouponResponse> coupons
) { }
