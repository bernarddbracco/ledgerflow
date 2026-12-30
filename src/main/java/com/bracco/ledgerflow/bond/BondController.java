package com.bracco.ledgerflow.bond;

import com.bracco.ledgerflow.bond.dto.BondCouponAuditResponse;
import com.bracco.ledgerflow.bond.dto.AdjustedBondCouponResponse;
import com.bracco.ledgerflow.bond.dto.BondCouponResponse;
import com.bracco.ledgerflow.bond.dto.BondCouponUpdateRequest;
import com.bracco.ledgerflow.bond.dto.BondResponse;
import com.bracco.ledgerflow.bond.dto.CreateBondRequest;
import com.bracco.ledgerflow.marketdata.tesouro.TreasuryDirectMarketDataService;
import com.bracco.ledgerflow.marketdata.tesouro.TreasuryDirectQuoteSnapshotResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bonds")
public class BondController {
    private final BondService service;
    private final BondCouponCalendarService calendarService;
    private final CurrentUserService currentUserService;
    private final TreasuryDirectMarketDataService treasuryMarketData;

    public BondController(BondService service, BondCouponCalendarService calendarService, CurrentUserService currentUserService,
            TreasuryDirectMarketDataService treasuryMarketData) {
        this.service = service;
        this.calendarService = calendarService;
        this.currentUserService = currentUserService;
        this.treasuryMarketData = treasuryMarketData;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BondResponse create(
            @Valid @RequestBody CreateBondRequest request, @AuthenticationPrincipal Object principal) {
        User actor = currentUserService.getAuthenticatedUser(principal);
        return service.create(request, actor);
    }

    @PutMapping("/{code}/{maturityDate}")
    public BondResponse update(
            @PathVariable String code, @PathVariable LocalDate maturityDate,
            @Valid @RequestBody CreateBondRequest request, @AuthenticationPrincipal Object principal) {
        User actor = currentUserService.getAuthenticatedUser(principal);
        return service.update(code.trim().toUpperCase(), maturityDate, request, actor);
    }

    @GetMapping
    public List<BondResponse> list() {
        return service.list();
    }

    @GetMapping("/{code}/{maturityDate}")
    public BondResponse get(@PathVariable String code, @PathVariable LocalDate maturityDate,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return service.get(code.trim().toUpperCase(), maturityDate, owner.getId());
    }

    @GetMapping("/{code}/{maturityDate}/market-data")
    public ResponseEntity<TreasuryDirectQuoteSnapshotResponse> marketData(
            @PathVariable String code, @PathVariable LocalDate maturityDate,
            @AuthenticationPrincipal Object principal) {
        currentUserService.getAuthenticatedUser(principal);
        TreasuryDirectQuoteSnapshotResponse quote =
                treasuryMarketData.latestQuote(code.trim().toUpperCase(), maturityDate);
        return quote == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(quote);
    }

    @GetMapping("/{code}/{maturityDate}/coupons")
    public List<BondCouponResponse> coupons(@PathVariable String code, @PathVariable LocalDate maturityDate) {
        return service.listCoupons(code.trim().toUpperCase(), maturityDate);
    }

    @GetMapping("/{code}/{maturityDate}/schedule")
    public List<AdjustedBondCouponResponse> adjustedSchedule(@PathVariable String code, @PathVariable LocalDate maturityDate,
            @RequestParam UUID portfolioId, @RequestParam(required = false) String businessDayConvention,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return calendarService.adjustedSchedule(code.trim().toUpperCase(), maturityDate, portfolioId, owner.getId(), businessDayConvention);
    }

    @PutMapping("/{code}/{maturityDate}/coupons/{couponId}")
    public BondCouponResponse updateCoupon(
            @PathVariable String code, @PathVariable LocalDate maturityDate, @PathVariable UUID couponId,
            @Valid @RequestBody BondCouponUpdateRequest request, @AuthenticationPrincipal Object principal) {
        User actor = currentUserService.getAuthenticatedUser(principal);
        return service.updateCoupon(code.trim().toUpperCase(), maturityDate, couponId, actor, request);
    }

    @GetMapping("/{code}/{maturityDate}/coupons/{couponId}/audit")
    public List<BondCouponAuditResponse> couponAudit(
            @PathVariable String code, @PathVariable LocalDate maturityDate, @PathVariable UUID couponId,
            @AuthenticationPrincipal Object principal) {
        User actor = currentUserService.getAuthenticatedUser(principal);
        return service.couponAudit(code.trim().toUpperCase(), maturityDate, couponId, actor);
    }
}
