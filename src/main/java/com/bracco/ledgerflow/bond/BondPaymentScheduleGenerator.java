package com.bracco.ledgerflow.bond;

import com.bracco.ledgerflow.bond.dto.BondCouponInput;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class BondPaymentScheduleGenerator {
    private BondPaymentScheduleGenerator() {}

    public static List<BondCouponInput> generate(
            LocalDate issueDate,
            LocalDate accrualStartDate,
            LocalDate maturityDate,
            Integer frequency,
            String amortizationType) {
        if (frequency == null) return List.of();
        if (!List.of(0, 1, 2, 4, 6, 12).contains(frequency)) {
            throw new IllegalArgumentException("Coupon frequency must be 0, 1, 2, 4, 6 or 12 per year");
        }
        if (maturityDate == null) throw new IllegalArgumentException("Bond maturity date is required");
        if (frequency == 0) {
            return List.of(new BondCouponInput(
                    maturityDate, new BigDecimal("100.000000"), "ISSUE_VALUE", false));
        }
        LocalDate anchor = accrualStartDate != null ? accrualStartDate : issueDate;
        if (anchor == null || !maturityDate.isAfter(anchor)) return List.of();

        int intervalMonths = 12 / frequency;
        List<LocalDate> dates = new ArrayList<>();
        for (int period = 1; period <= 600; period++) {
            LocalDate date = anchor.plusMonths((long) intervalMonths * period);
            if (!date.isBefore(maturityDate)) {
                dates.add(maturityDate);
                break;
            }
            dates.add(date);
        }
        if (dates.isEmpty() || !dates.get(dates.size() - 1).equals(maturityDate)) {
            dates.add(maturityDate);
        }

        List<BondCouponInput> result = new ArrayList<>();
        for (int i = 0; i < dates.size(); i++) {
            BigDecimal amortization = BigDecimal.ZERO.setScale(6);
            if (i == dates.size() - 1
                    && ("BULLET".equalsIgnoreCase(amortizationType)
                    || "PERIODIC_INTEREST".equalsIgnoreCase(amortizationType))) {
                amortization = new BigDecimal("100.000000");
            }
            result.add(new BondCouponInput(dates.get(i), amortization, "ISSUE_VALUE", false));
        }
        if ("SAC".equalsIgnoreCase(amortizationType) && !result.isEmpty()) {
            BigDecimal installment = new BigDecimal("100").divide(
                    BigDecimal.valueOf(result.size()), 6, RoundingMode.DOWN);
            BigDecimal allocated = BigDecimal.ZERO;
            List<BondCouponInput> sac = new ArrayList<>();
            for (int i = 0; i < result.size(); i++) {
                BigDecimal percent = i == result.size() - 1
                        ? new BigDecimal("100").subtract(allocated) : installment;
                allocated = allocated.add(percent);
                sac.add(new BondCouponInput(result.get(i).paymentDate(), percent, "ISSUE_VALUE", false));
            }
            return List.copyOf(sac);
        }
        return List.copyOf(result);
    }
}
