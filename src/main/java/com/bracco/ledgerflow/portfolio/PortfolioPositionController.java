package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import java.util.List;
import java.util.UUID;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/positions")
public class PortfolioPositionController {

    private final PortfolioPositionViewService positionService;
    private final CurrentUserService currentUserService;

    public PortfolioPositionController(
            PortfolioPositionViewService positionService,
            CurrentUserService currentUserService) {
        this.positionService = positionService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public List<PortfolioPositionResponse> getPositions(
            @PathVariable UUID portfolioId,
            @RequestParam(defaultValue = "PREFER_PERSONAL") ValuationPriceSelection.Policy pricePolicy,
            @RequestParam(required = false) LocalDate priceDate,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        LocalDate asOf = priceDate == null ? LocalDate.now(ZoneId.of("America/Sao_Paulo")) : priceDate;
        return positionService.getPositions(portfolioId, owner.getId(), asOf, pricePolicy);
    }
}
