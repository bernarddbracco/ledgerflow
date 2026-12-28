package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.investment.dto.InvestmentLotCouponResponse;
import com.bracco.ledgerflow.investment.dto.UpdateInvestmentLotCouponRequest;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/investment-lots/{lotId}/coupons")
public class InvestmentLotCouponScheduleController {
    private final InvestmentLotCouponScheduleService service;
    private final CurrentUserService currentUserService;

    public InvestmentLotCouponScheduleController(
            InvestmentLotCouponScheduleService service, CurrentUserService currentUserService) {
        this.service = service;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public List<InvestmentLotCouponResponse> list(
            @PathVariable UUID portfolioId, @PathVariable UUID lotId,
            @AuthenticationPrincipal Object principal) {
        return service.list(portfolioId, lotId, currentUserService.getAuthenticatedUser(principal));
    }

    @PostMapping("/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public List<InvestmentLotCouponResponse> generate(
            @PathVariable UUID portfolioId, @PathVariable UUID lotId,
            @AuthenticationPrincipal Object principal) {
        return service.generate(portfolioId, lotId, currentUserService.getAuthenticatedUser(principal));
    }

    @PutMapping("/{couponId}")
    public InvestmentLotCouponResponse update(
            @PathVariable UUID portfolioId, @PathVariable UUID lotId, @PathVariable UUID couponId,
            @Valid @RequestBody UpdateInvestmentLotCouponRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return service.update(portfolioId, lotId, couponId, owner, request);
    }
}
