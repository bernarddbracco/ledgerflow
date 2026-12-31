package com.bracco.ledgerflow.capital;

import com.bracco.ledgerflow.capital.dto.CapitalFlowResponse;
import com.bracco.ledgerflow.capital.dto.CreateCapitalFlowRequest;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/capital-flows")
public class CapitalFlowController {
    private final CapitalFlowService capitalFlowService;
    private final CurrentUserService currentUserService;

    public CapitalFlowController(CapitalFlowService capitalFlowService, CurrentUserService currentUserService) {
        this.capitalFlowService = capitalFlowService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CapitalFlowResponse create(
            @Valid @RequestBody CreateCapitalFlowRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return capitalFlowService.create(owner.getId(), request);
    }

    @GetMapping
    public List<CapitalFlowResponse> list(
            @RequestParam(required = false) String currency,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return capitalFlowService.list(owner.getId(), currency);
    }
}
