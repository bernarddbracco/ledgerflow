package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/positions")
public class PortfolioPositionController {

    private final InvestmentPositionProjectionService positionService;
    private final CurrentUserService currentUserService;

    public PortfolioPositionController(
            InvestmentPositionProjectionService positionService,
            CurrentUserService currentUserService) {
        this.positionService = positionService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public List<PortfolioPositionResponse> getPositions(
            @PathVariable UUID portfolioId,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return positionService.getPositions(portfolioId, owner.getId()).stream()
                .map(PortfolioPositionResponse::from)
                .toList();
    }
}
