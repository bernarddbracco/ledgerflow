package com.bracco.ledgerflow.transfer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.bracco.ledgerflow.transfer.dto.CreateTransferRequest;
import com.bracco.ledgerflow.transfer.dto.TransferResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {
    private final TransferService transferService;
    private final CurrentUserService currentUserService;

    public TransferController(TransferService transferService, CurrentUserService currentUserService) {
        this.transferService = transferService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    public ResponseEntity<TransferResponse> createTransfer(
            @Valid @RequestBody CreateTransferRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        TransferResult result = transferService.transfer(request.sourceAccountId(),
                request.destinationAccountId(), request.sourcePortfolioId(),
                request.destinationPortfolioId(), request.amount(), owner, idempotencyKey);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(TransferResponse.from(result.transfer()));
    }

    @GetMapping
    public Page<TransferResponse> getTransfers(@PageableDefault(size = 10) Pageable pageable,
                                               @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return transferService.getTransfers(owner, pageable);
    }
}
