package com.bracco.ledgerflow.investment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Set;

/**
 * Shared validation and normalization for fixed-income contractual terms.
 * New canonical terms are stored on the Bond master record; the legacy lot fields
 * remain only to preserve historical records.
 */
public record FixedIncomeContractTerms(
        String indexer,
        BigDecimal contractedRate,
        ContractedRateUnit contractedRateUnit,
        LocalDate issueDate,
        LocalDate accrualStartDate,
        LocalDate maturityDate,
        Integer couponPaymentsPerYear,
        BigDecimal preFixedRatePercent,
        String yieldDayBasis,
        String yieldRateConvention,
        String dayCountConvention,
        String amortizationType
) {
    private static final Set<String> DAY_COUNTS =
            Set.of("ACT_365", "ACT_360", "BUSINESS_252", "THIRTY_360");
    private static final Set<String> AMORTIZATION_TYPES =
            Set.of("BULLET", "PERIODIC_INTEREST", "PRICE", "SAC", "CUSTOM");
    private static final Set<Integer> COUPON_FREQUENCIES = Set.of(0, 1, 2, 4, 6, 12);

    public FixedIncomeContractTerms(
            String indexer,
            BigDecimal contractedRate,
            ContractedRateUnit contractedRateUnit,
            LocalDate issueDate,
            LocalDate accrualStartDate,
            LocalDate maturityDate,
            Integer couponPaymentsPerYear,
            String dayCountConvention,
            String amortizationType) {
        this(indexer, contractedRate, contractedRateUnit, issueDate, accrualStartDate, maturityDate,
                couponPaymentsPerYear, null, null, null, dayCountConvention, amortizationType);
    }

    public FixedIncomeContractTerms(
            String indexer,
            BigDecimal contractedRate,
            ContractedRateUnit contractedRateUnit,
            LocalDate maturityDate,
            String dayCountConvention,
            String amortizationType) {
        this(indexer, contractedRate, contractedRateUnit, null, null, maturityDate,
                null, null, null, null, dayCountConvention, amortizationType);
    }

    public boolean isEmpty() {
        return (indexer == null || indexer.isBlank())
                && contractedRate == null
                && contractedRateUnit == null
                && issueDate == null
                && accrualStartDate == null
                && maturityDate == null
                && couponPaymentsPerYear == null
                && preFixedRatePercent == null
                && (yieldDayBasis == null || yieldDayBasis.isBlank())
                && (yieldRateConvention == null || yieldRateConvention.isBlank())
                && (dayCountConvention == null || dayCountConvention.isBlank())
                && (amortizationType == null || amortizationType.isBlank());
    }

    public void validate(LocalDate tradeDate) {
        if ((contractedRate == null) != (contractedRateUnit == null)) {
            throw new IllegalArgumentException("Contracted rate and rate unit must be provided together");
        }
        if (contractedRate != null && contractedRate.signum() < 0) {
            throw new IllegalArgumentException("Contracted rate cannot be negative");
        }
        if (contractedRate != null) {
            try {
                contractedRate.setScale(10, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException("Contracted rate cannot have more than 10 decimal places");
            }
            if (contractedRate.precision() - contractedRate.scale() > 8) {
                throw new IllegalArgumentException("Contracted rate exceeds the supported precision");
            }
        }
        if (indexer != null && indexer.trim().length() > 30) {
            throw new IllegalArgumentException("Indexer cannot exceed 30 characters");
        }
        if (issueDate != null && issueDate.isAfter(tradeDate)) {
            throw new IllegalArgumentException("Issue date cannot be after the purchase date");
        }
        if (maturityDate != null && maturityDate.isBefore(tradeDate)) {
            throw new IllegalArgumentException("Maturity date cannot precede the purchase date");
        }
        if (issueDate != null && maturityDate != null && !issueDate.isBefore(maturityDate)) {
            throw new IllegalArgumentException("Issue date must be before maturity date");
        }
        if (accrualStartDate != null && issueDate != null && accrualStartDate.isBefore(issueDate)) {
            throw new IllegalArgumentException("Accrual start date cannot precede issue date");
        }
        if (accrualStartDate != null && maturityDate != null && !accrualStartDate.isBefore(maturityDate)) {
            throw new IllegalArgumentException("Accrual start date must be before maturity date");
        }
        if (couponPaymentsPerYear != null && !COUPON_FREQUENCIES.contains(couponPaymentsPerYear)) {
            throw new IllegalArgumentException("Coupon frequency must be 0, 1, 2, 4, 6 or 12 per year");
        }
        if (preFixedRatePercent != null && !"PREFIXED".equalsIgnoreCase(indexer)) {
            throw new IllegalArgumentException("Pre-fixed rate can only be provided for PREFIXED instruments");
        }
        if ((yieldDayBasis == null) != (yieldRateConvention == null)) {
            throw new IllegalArgumentException("Yield day basis and rate convention must be provided together");
        }
        if (preFixedRatePercent != null && preFixedRatePercent.signum() < 0) {
            throw new IllegalArgumentException("Pre-fixed rate cannot be negative");
        }
        if (preFixedRatePercent != null) {
            try {
                preFixedRatePercent.setScale(10, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException("Pre-fixed rate cannot have more than 10 decimal places");
            }
            if (preFixedRatePercent.precision() - preFixedRatePercent.scale() > 8) {
                throw new IllegalArgumentException("Pre-fixed rate exceeds the supported precision");
            }
        }
        if (yieldDayBasis != null && !Set.of("BUSINESS_DAYS", "CALENDAR_DAYS").contains(yieldDayBasis)) {
            throw new IllegalArgumentException("Yield day basis must be BUSINESS_DAYS or CALENDAR_DAYS");
        }
        if (yieldRateConvention != null && !Set.of("EXPONENTIAL", "LINEAR").contains(yieldRateConvention)) {
            throw new IllegalArgumentException("Yield rate convention must be EXPONENTIAL or LINEAR");
        }
        if (dayCountConvention != null && !dayCountConvention.isBlank()
                && !DAY_COUNTS.contains(dayCountConvention)) {
            throw new IllegalArgumentException("Unsupported day-count convention");
        }
        if (amortizationType != null && !amortizationType.isBlank()
                && !AMORTIZATION_TYPES.contains(amortizationType)) {
            throw new IllegalArgumentException("Unsupported amortization type");
        }
    }

    public String normalizedIndexer() {
        return indexer == null || indexer.isBlank() ? null : indexer.trim().toUpperCase();
    }

    public String normalizedDayCountConvention() {
        return dayCountConvention == null || dayCountConvention.isBlank() ? null : dayCountConvention;
    }

    public String normalizedAmortizationType() {
        return amortizationType == null || amortizationType.isBlank() ? null : amortizationType;
    }
}
