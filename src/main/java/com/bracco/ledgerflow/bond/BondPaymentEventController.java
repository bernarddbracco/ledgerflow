package com.bracco.ledgerflow.bond;

import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bond-payment-events")
public class BondPaymentEventController {
    private final BondPaymentEventService service;
    private final CurrentUserService currentUserService;

    public BondPaymentEventController(BondPaymentEventService service, CurrentUserService currentUserService) {
        this.service = service;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public List<Map<String, Object>> list(@AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return service.list(owner);
    }

    @GetMapping("/{eventId}")
    public Map<String, Object> detail(
            @AuthenticationPrincipal Object principal, @PathVariable UUID eventId) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return service.detail(owner, eventId);
    }

    @PostMapping
    public Map<String, Object> create(
            @AuthenticationPrincipal Object principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateBondPaymentEventRequest request) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return service.create(owner, request, idempotencyKey);
    }

    @PutMapping("/{eventId}/portfolios/{portfolioId}/actual-tax")
    public Map<String, Object> updateActualTax(
            @AuthenticationPrincipal Object principal,
            @PathVariable UUID eventId,
            @PathVariable UUID portfolioId,
            @Valid @RequestBody UpdateBondPaymentActualTaxRequest request) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return service.updateActualTax(owner, eventId, portfolioId, request);
    }
}
