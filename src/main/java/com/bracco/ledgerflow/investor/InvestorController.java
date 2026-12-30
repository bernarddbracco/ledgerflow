package com.bracco.ledgerflow.investor;

import com.bracco.ledgerflow.investor.dto.CreateInvestorRequest;
import com.bracco.ledgerflow.investor.dto.InvestorResponse;
import com.bracco.ledgerflow.investor.dto.UpdateInvestorRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/investors")
public class InvestorController {

    private final InvestorService investorService;
    private final CurrentUserService currentUserService;

    public InvestorController(InvestorService investorService, CurrentUserService currentUserService) {
        this.investorService = investorService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InvestorResponse create(
            @Valid @RequestBody CreateInvestorRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestorResponse.from(investorService.create(
                request.type(), request.name(), request.documentNumber(),
                request.email(), request.phone(), owner));
    }

    @GetMapping
    public List<InvestorResponse> getAll(
            @RequestParam(required = false) InvestorStatus status,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return investorService.getAll(owner.getId(), status).stream()
                .map(InvestorResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public InvestorResponse getById(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestorResponse.from(investorService.getById(id, owner.getId()));
    }

    @PutMapping("/{id}")
    public InvestorResponse update(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateInvestorRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestorResponse.from(investorService.update(
                id, request.type(), request.name(), request.documentNumber(),
                request.email(), request.phone(), owner.getId()));
    }

    @PatchMapping("/{id}/archive")
    public InvestorResponse archive(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestorResponse.from(investorService.archive(id, owner.getId()));
    }
}
