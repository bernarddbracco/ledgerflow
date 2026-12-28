package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.investment.dto.InvestmentLotCouponResponse;
import com.bracco.ledgerflow.investment.dto.UpdateInvestmentLotCouponRequest;
import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.user.User;
import com.github.f4b6a3.uuid.UuidCreator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvestmentLotCouponScheduleService {
    private static final Set<String> AMORTIZATION_BASES = Set.of("ISSUE_VALUE", "COUPON_DATE_VALUE");
    private final InvestmentLotRepository lotRepository;
    private final JdbcTemplate jdbcTemplate;

    public InvestmentLotCouponScheduleService(InvestmentLotRepository lotRepository, JdbcTemplate jdbcTemplate) {
        this.lotRepository = lotRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public List<InvestmentLotCouponResponse> list(UUID portfolioId, UUID lotId, User owner) {
        requireLot(portfolioId, lotId, owner);
        return jdbcTemplate.query("""
                SELECT id, investment_lot_id, coupon_number, payment_date,
                       amortization_percent, amortization_basis, interest_reincorporated
                FROM public.investment_lot_coupon_schedule
                WHERE investment_lot_id = ?
                ORDER BY coupon_number
                """, (rs, row) -> new InvestmentLotCouponResponse(
                rs.getObject("id", UUID.class),
                rs.getObject("investment_lot_id", UUID.class),
                rs.getInt("coupon_number"),
                rs.getObject("payment_date", LocalDate.class),
                rs.getBigDecimal("amortization_percent"),
                rs.getString("amortization_basis"),
                rs.getBoolean("interest_reincorporated")), lotId);
    }

    @Transactional
    public List<InvestmentLotCouponResponse> generate(UUID portfolioId, UUID lotId, User owner) {
        InvestmentLot lot = requireLot(portfolioId, lotId, owner);
        Integer frequency = lot.getCouponPaymentsPerYear();
        LocalDate accrualStart = lot.getAccrualStartDate();
        LocalDate maturity = lot.getMaturityDate();
        if (frequency == null || frequency <= 0 || accrualStart == null || maturity == null) {
            throw new IllegalArgumentException(
                    "Coupon frequency, accrual start date and maturity date are required to generate a schedule");
        }
        if (maturity.isBefore(accrualStart)) {
            throw new IllegalArgumentException("Maturity date cannot precede accrual start date");
        }
        int intervalMonths = 12 / frequency;
        jdbcTemplate.update("DELETE FROM public.investment_lot_coupon_schedule WHERE investment_lot_id = ?", lotId);
        int couponNumber = 1;
        LocalDate paymentDate = accrualStart.plusMonths(intervalMonths);
        while (paymentDate.isBefore(maturity)) {
            insertCoupon(lotId, couponNumber++, paymentDate);
            paymentDate = accrualStart.plusMonths((long) intervalMonths * couponNumber);
        }
        if (couponNumber == 1 || !paymentDate.minusMonths(intervalMonths).equals(maturity)) {
            insertCoupon(lotId, couponNumber, maturity);
        }
        return list(portfolioId, lotId, owner);
    }

    @Transactional
    public InvestmentLotCouponResponse update(
            UUID portfolioId, UUID lotId, UUID couponId, User owner, UpdateInvestmentLotCouponRequest request) {
        InvestmentLot lot = requireLot(portfolioId, lotId, owner);
        if (lot.getAccrualStartDate() == null || lot.getMaturityDate() == null
                || request.paymentDate().isBefore(lot.getAccrualStartDate())
                || request.paymentDate().isAfter(lot.getMaturityDate())) {
            throw new IllegalArgumentException("Coupon payment date must be within the accrual and maturity dates");
        }
        String basis = request.amortizationBasis().trim().toUpperCase();
        if (!AMORTIZATION_BASES.contains(basis)) {
            throw new IllegalArgumentException("Amortization basis must be ISSUE_VALUE or COUPON_DATE_VALUE");
        }
        Integer duplicatePaymentDate = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM public.investment_lot_coupon_schedule
                WHERE investment_lot_id = ? AND payment_date = ? AND id <> ?
                """, Integer.class, lotId, request.paymentDate(), couponId);
        if (duplicatePaymentDate != null && duplicatePaymentDate > 0) {
            throw new IllegalArgumentException("Another coupon already uses this payment date");
        }
        if ("ISSUE_VALUE".equals(basis)) {
            BigDecimal otherIssueBaseAmortization = jdbcTemplate.queryForObject("""
                    SELECT COALESCE(SUM(amortization_percent), 0)
                    FROM public.investment_lot_coupon_schedule
                    WHERE investment_lot_id = ? AND amortization_basis = 'ISSUE_VALUE' AND id <> ?
                    """, BigDecimal.class, lotId, couponId);
            if (otherIssueBaseAmortization.add(request.amortizationPercent()).compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Total amortization based on issue value cannot exceed 100%");
            }
        }
        int updated = jdbcTemplate.update("""
                UPDATE public.investment_lot_coupon_schedule
                SET payment_date = ?, amortization_percent = ?, amortization_basis = ?,
                    interest_reincorporated = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND investment_lot_id = ?
                """, request.paymentDate(), request.amortizationPercent(), basis,
                request.interestReincorporated(), couponId, lotId);
        if (updated == 0) {
            throw new IllegalArgumentException("Coupon schedule item was not found");
        }
        return jdbcTemplate.queryForObject("""
                SELECT id, investment_lot_id, coupon_number, payment_date,
                       amortization_percent, amortization_basis, interest_reincorporated
                FROM public.investment_lot_coupon_schedule
                WHERE id = ?
                """, (rs, row) -> new InvestmentLotCouponResponse(
                rs.getObject("id", UUID.class), rs.getObject("investment_lot_id", UUID.class),
                rs.getInt("coupon_number"), rs.getObject("payment_date", LocalDate.class),
                rs.getBigDecimal("amortization_percent"), rs.getString("amortization_basis"),
                rs.getBoolean("interest_reincorporated")), couponId);
    }

    private InvestmentLot requireLot(UUID portfolioId, UUID lotId, User owner) {
        if (owner == null || owner.getId() == null) {
            throw new IllegalArgumentException("Authenticated lot owner is required");
        }
        InvestmentLot lot = lotRepository.findByIdAndPortfolioIdAndOwnerIdForUpdate(
                        lotId, portfolioId, owner.getId())
                .orElseThrow(() -> new InvestmentLotNotFoundException(lotId));
        if (lot.getInstrument().getAssetClass() != AssetClass.FIXED_INCOME) {
            throw new IllegalArgumentException("Coupon schedules are only available for fixed-income lots");
        }
        return lot;
    }

    private void insertCoupon(UUID lotId, int couponNumber, LocalDate paymentDate) {
        jdbcTemplate.update("""
                INSERT INTO public.investment_lot_coupon_schedule
                    (id, investment_lot_id, coupon_number, payment_date, amortization_percent,
                     amortization_basis, interest_reincorporated)
                VALUES (?, ?, ?, ?, 0, 'ISSUE_VALUE', FALSE)
                """, UuidCreator.getTimeOrderedEpoch(), lotId, couponNumber, paymentDate);
    }
}
