package com.bracco.ledgerflow.lending;

import com.bracco.ledgerflow.lending.dto.CloseSecuritiesLendingRequest;
import com.bracco.ledgerflow.lending.dto.CreateSecuritiesLendingRequest;
import com.bracco.ledgerflow.lending.dto.SecuritiesLendingResponse;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/securities-lending")
public class SecuritiesLendingController {
    private final SecuritiesLendingService service;
    private final CurrentUserService currentUserService;

    public SecuritiesLendingController(SecuritiesLendingService service, CurrentUserService currentUserService) {
        this.service = service;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SecuritiesLendingResponse create(
            @Valid @RequestBody CreateSecuritiesLendingRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return SecuritiesLendingResponse.from(service.create(owner.getId(), request));
    }

    @GetMapping
    public List<SecuritiesLendingResponse> list(
            @RequestParam UUID portfolioId,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return service.list(owner.getId(), portfolioId).stream().map(SecuritiesLendingResponse::from).toList();
    }

    @PostMapping("/{id}/close")
    public SecuritiesLendingResponse close(
            @PathVariable UUID id,
            @Valid @RequestBody CloseSecuritiesLendingRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return SecuritiesLendingResponse.from(service.close(owner.getId(), id, request.reason()));
    }
}
