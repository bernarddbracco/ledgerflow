package com.bracco.ledgerflow.bond.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CreateBondRequest(
        @NotBlank @Size(max = 40) @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._+-]{0,39}") String code,
        @NotBlank @Size(max = 150) String name,
        @Pattern(regexp = "[A-Za-z]{3}") String currency,
        @Pattern(regexp = "[A-Za-z0-9]{12}") String isin,
        @Size(max = 150) String issuer,
        @Size(max = 30) String exchange,
        String indexer,
        @DecimalMin("0.0") @Digits(integer = 8, fraction = 10) BigDecimal contractedRate,
        String contractedRateUnit,
        LocalDate issueDate,
        LocalDate accrualStartDate,
        @NotNull LocalDate maturityDate,
        Integer couponPaymentsPerYear,
        @DecimalMin("0.0") @Digits(integer = 8, fraction = 10) BigDecimal preFixedRatePercent,
        String yieldDayBasis,
        String yieldRateConvention,
        String dayCountConvention,
        String amortizationType,
        String amortizationBasis,
        String businessDayConvention,
        @Valid List<BondCouponInput> coupons,
        UUID instrumentId,
        UUID issuerId,
        @Pattern(regexp = "[A-Za-z]{2}") String issuerCountryCode,
        String bondCategory,
        String brazilianTaxIncentive
) {
    public CreateBondRequest(
            String code, String name, String currency, String isin, String issuer, String exchange,
            String indexer, BigDecimal contractedRate, String contractedRateUnit,
            LocalDate issueDate, LocalDate accrualStartDate, LocalDate maturityDate,
            Integer couponPaymentsPerYear, BigDecimal preFixedRatePercent, String yieldDayBasis,
            String yieldRateConvention, String dayCountConvention, String amortizationType,
            String amortizationBasis, String businessDayConvention, List<BondCouponInput> coupons,
            UUID instrumentId, UUID issuerId) {
        this(code, name, currency, isin, issuer, exchange, indexer, contractedRate, contractedRateUnit,
                issueDate, accrualStartDate, maturityDate, couponPaymentsPerYear, preFixedRatePercent,
                yieldDayBasis, yieldRateConvention, dayCountConvention, amortizationType, amortizationBasis,
                businessDayConvention, coupons, instrumentId, issuerId, "BR", "OTHER", "NONE");
    }
}
