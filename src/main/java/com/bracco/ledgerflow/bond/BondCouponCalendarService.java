package com.bracco.ledgerflow.bond;
import com.bracco.ledgerflow.bond.dto.AdjustedBondCouponResponse;
import com.bracco.ledgerflow.bond.dto.BondResponse;
import com.bracco.ledgerflow.portfolio.Portfolio;
import com.bracco.ledgerflow.portfolio.PortfolioService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class BondCouponCalendarService {
    private final BondService bondService;
    private final PortfolioService portfolioService;
    public BondCouponCalendarService(BondService bondService, PortfolioService portfolioService) {
        this.bondService = bondService; this.portfolioService = portfolioService;
    }
    @Transactional(readOnly = true)
    public List<AdjustedBondCouponResponse> adjustedSchedule(String code, LocalDate maturityDate, UUID portfolioId, UUID ownerId, String requestedConvention) {
        Portfolio portfolio = portfolioService.getById(portfolioId, ownerId);
        if (portfolio.getCountryCode() == null || portfolio.getCountryCode().isBlank())
            throw new IllegalArgumentException("Set the portfolio country before calculating adjusted coupon dates");
        BondResponse bond = bondService.get(code, maturityDate);
        String convention = BondPaymentScheduleGenerator.normalizeBusinessDayConvention(
                requestedConvention == null || requestedConvention.isBlank() ? bond.businessDayConvention() : requestedConvention);
        if (convention == null) throw new IllegalArgumentException("Set the Bond business day convention before calculating adjusted coupon dates");
        String calendarId = BusinessDayDateAdjuster.calendarIdForCountry(portfolio.getCountryCode());
        return bond.coupons().stream().map(coupon -> new AdjustedBondCouponResponse(
                coupon.id(), coupon.couponNumber(), coupon.paymentDate(),
                BusinessDayDateAdjuster.adjust(coupon.paymentDate(), portfolio.getCountryCode(), convention),
                portfolio.getCountryCode(), calendarId, convention)).toList();
    }
}
