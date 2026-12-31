package com.bracco.ledgerflow.transfer;

import com.bracco.ledgerflow.transfer.dto.CreatePortfolioTransferRequest;
import com.bracco.ledgerflow.transfer.dto.PortfolioTransferResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolio-transfers")
public class PortfolioTransferController {
    private final PortfolioTransferService transferService;
    private final CurrentUserService currentUserService;

    public PortfolioTransferController(PortfolioTransferService transferService, CurrentUserService currentUserService) {
        this.transferService = transferService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    public ResponseEntity<PortfolioTransferResponse> transfer(
            @Valid @RequestBody CreatePortfolioTransferRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        PortfolioTransferResponse response = transferService.transfer(owner, request, idempotencyKey);
        return ResponseEntity.status(response.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(response);
    }
}
