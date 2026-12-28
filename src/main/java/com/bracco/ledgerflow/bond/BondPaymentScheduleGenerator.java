package com.bracco.ledgerflow.bond;
import com.bracco.ledgerflow.bond.dto.BondCouponInput;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
public final class BondPaymentScheduleGenerator {
    private static final BigDecimal HUNDRED = new BigDecimal("100.000000");
    private BondPaymentScheduleGenerator() {}
    public static List<BondCouponInput> generate(LocalDate issueDate, LocalDate accrualStartDate,
            LocalDate maturityDate, Integer frequency, String amortizationType, String amortizationBasis) {
        if (frequency == null) return List.of();
        if (!List.of(0, 1, 2, 4, 6, 12).contains(frequency)) throw new IllegalArgumentException("Coupon frequency must be 0, 1, 2, 4, 6 or 12 per year");
        if (maturityDate == null) throw new IllegalArgumentException("Bond maturity date is required");
        String basis = normalizeBasis(amortizationBasis);
        if (frequency == 0) return List.of(new BondCouponInput(maturityDate, "COUPON_DATE_VALUE".equals(basis) ? HUNDRED : null, false));
        // Issue date anchors contractual coupon dates; accrual start filters the first eligible payment.
        LocalDate anchor = issueDate != null ? issueDate : accrualStartDate;
        if (anchor == null || !maturityDate.isAfter(anchor)) return List.of();
        LocalDate accrualBoundary = accrualStartDate != null ? accrualStartDate : anchor;
        int intervalMonths = 12 / frequency;
        boolean eom = anchor.getDayOfMonth() == anchor.lengthOfMonth();
        int day = anchor.getDayOfMonth();
        List<LocalDate> dates = new ArrayList<>();
        for (int period = 1; period <= 600; period++) {
            YearMonth month = YearMonth.from(anchor).plusMonths((long) intervalMonths * period);
            LocalDate date = eom ? month.atEndOfMonth() : month.atDay(Math.min(day, month.lengthOfMonth()));
            if (!date.isAfter(accrualBoundary)) continue;
            if (!date.isBefore(maturityDate)) { dates.add(maturityDate); break; }
            dates.add(date);
        }
        if (dates.isEmpty() || !dates.get(dates.size()-1).equals(maturityDate)) dates.add(maturityDate);
        List<BondCouponInput> result = new ArrayList<>();
        for (int i=0;i<dates.size();i++) {
            boolean last=i==dates.size()-1;
            BigDecimal percent=last?null:BigDecimal.ZERO.setScale(6);
            if(last && "COUPON_DATE_VALUE".equals(basis)) percent=HUNDRED;
            result.add(new BondCouponInput(dates.get(i),percent,false));
        }
        if ("SAC".equalsIgnoreCase(amortizationType) && !result.isEmpty()) {
            BigDecimal installment=HUNDRED.divide(BigDecimal.valueOf(result.size()),6,RoundingMode.DOWN);
            BigDecimal outstanding=HUNDRED;
            List<BondCouponInput> sac=new ArrayList<>();
            for(int i=0;i<result.size();i++){
                BigDecimal percent;
                if("ISSUE_VALUE".equals(basis)) percent=i==result.size()-1?null:installment;
                else { percent=i==result.size()-1?HUNDRED:installment.multiply(HUNDRED).divide(outstanding,6,RoundingMode.HALF_UP); outstanding=outstanding.subtract(installment); }
                sac.add(new BondCouponInput(result.get(i).paymentDate(),percent,false));
            }
            return List.copyOf(sac);
        }
        return List.copyOf(result);
    }
    public static String normalizeBasis(String basis) {
        String value=basis==null||basis.isBlank()?"ISSUE_VALUE":basis.trim().toUpperCase();
        if(!List.of("ISSUE_VALUE","COUPON_DATE_VALUE").contains(value)) throw new IllegalArgumentException("Unsupported amortization basis");
        return value;
    }
    public static String normalizeBusinessDayConvention(String convention) {
        if(convention==null||convention.isBlank()) return null;
        String value=convention.trim().toUpperCase();
        if(!List.of("FOLLOWING","MODIFIED_FOLLOWING","PRECEDING").contains(value)) throw new IllegalArgumentException("Unsupported business day convention");
        return value;
    }
}
