package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioRequest;
import com.bracco.ledgerflow.portfolio.dto.PortfolioResponse;
import com.bracco.ledgerflow.portfolio.dto.UpdatePortfolioRequest;
import com.bracco.ledgerflow.portfolio.dto.UpdatePortfolioCountryRequest;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolios")
public class PortfolioController {

    private final PortfolioService portfolioService;
    private final CurrentUserService currentUserService;

    public PortfolioController(
            PortfolioService portfolioService,
            CurrentUserService currentUserService) {
        this.portfolioService = portfolioService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PortfolioResponse create(
            @Valid @RequestBody CreatePortfolioRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return PortfolioResponse.from(portfolioService.create(
                request.name(), request.description(), request.baseCurrency(), request.countryCode(), request.investorId(), owner));
    }

    @GetMapping
    public List<PortfolioResponse> getAll(@AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return portfolioService.getAll(owner.getId()).stream()
                .map(PortfolioResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public PortfolioResponse getById(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return PortfolioResponse.from(portfolioService.getById(id, owner.getId()));
    }

    @PutMapping("/{id}")
    public PortfolioResponse update(
            @PathVariable UUID id,
            @Valid @RequestBody UpdatePortfolioRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return PortfolioResponse.from(portfolioService.update(
                id, request.name(), request.description(), request.baseCurrency(),
                request.countryCode(), request.investorId(), owner.getId()));
    }

    @PutMapping("/{id}/country")
    public PortfolioResponse updateCountry(@PathVariable UUID id, @Valid @RequestBody UpdatePortfolioCountryRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return PortfolioResponse.from(portfolioService.updateCountryCode(id, request.countryCode(), owner.getId()));
    }

    @PatchMapping("/{id}/archive")
    public PortfolioResponse archive(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return PortfolioResponse.from(portfolioService.archive(id, owner.getId()));
    }
}
