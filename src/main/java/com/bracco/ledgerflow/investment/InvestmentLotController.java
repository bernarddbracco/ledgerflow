package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.investment.dto.InvestmentLotResponse;
import com.bracco.ledgerflow.investment.dto.UpdateInvestmentLotTermsRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import com.bracco.ledgerflow.portfolio.PortfolioNotFoundException;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.transaction.annotation.Transactional;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/lots")
public class InvestmentLotController {

    private final PortfolioRepository portfolioRepository;
    private final InvestmentLotRepository lotRepository;
    private final CurrentUserService currentUserService;
    private final InvestmentLotTermsService termsService;

    public InvestmentLotController(
            PortfolioRepository portfolioRepository,
            InvestmentLotRepository lotRepository,
            CurrentUserService currentUserService,
            InvestmentLotTermsService termsService) {
        this.portfolioRepository = portfolioRepository;
        this.lotRepository = lotRepository;
        this.currentUserService = currentUserService;
        this.termsService = termsService;
    }

    @PutMapping("/{lotId}/terms")
    @ResponseStatus(HttpStatus.OK)
    @Transactional
    public InvestmentLotResponse updateTerms(
            @PathVariable UUID portfolioId,
            @PathVariable UUID lotId,
            @Valid @RequestBody UpdateInvestmentLotTermsRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestmentLotResponse.from(termsService.update(portfolioId, lotId, owner, request));
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<InvestmentLotResponse> getLots(
            @PathVariable UUID portfolioId,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        portfolioRepository.findByIdAndOwnerId(portfolioId, owner.getId())
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));
        return lotRepository.findAllByPortfolioIdAndOwnerId(portfolioId, owner.getId()).stream()
                .map(InvestmentLotResponse::from)
                .toList();
    }
}
