
package com.bracco.ledgerflow.transfer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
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

    public TransferController(
            TransferService transferService,
            CurrentUserService currentUserService) {
        this.transferService = transferService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse createTransfer(
            @Valid @RequestBody CreateTransferRequest request,
            @AuthenticationPrincipal OidcUser oidcUser) {

        User owner = currentUserService.getOrCreateUser(oidcUser);

        Transfer transfer = transferService.transfer(
                request.sourceAccountId(),
                request.destinationAccountId(),
                request.amount(),
                owner
        );

        return TransferResponse.from(transfer);
    }

    @GetMapping
    public Page<TransferResponse> getTransfers(
            @PageableDefault(size = 10) Pageable pageable,
            @AuthenticationPrincipal OidcUser oidcUser) {

        User owner = currentUserService.getOrCreateUser(oidcUser);

        return transferService.getTransfers(owner, pageable);
    }
}
