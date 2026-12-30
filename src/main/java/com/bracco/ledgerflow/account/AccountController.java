package com.bracco.ledgerflow.account;

import com.bracco.ledgerflow.account.dto.AccountResponse;
import com.bracco.ledgerflow.account.dto.CreateAccountRequest;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;
    private final CurrentUserService currentUserService;

    public AccountController(
            AccountService accountService,
            CurrentUserService currentUserService) {
        this.accountService = accountService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse createAccount(
            @Valid @RequestBody CreateAccountRequest request,
            @AuthenticationPrincipal Object principal) {

        User owner = currentUserService.getAuthenticatedUser(principal);

        Account account = accountService.createAccount(
                request.accountNumber(),
                request.accountHolder(),
                request.initialBalance(),
                owner,
                request.institutionId(),
                request.currency(),
                request.accountType()
        );

        return AccountResponse.from(account);
    }

    @GetMapping("/{id}")
    public AccountResponse getAccount(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {

        User owner = currentUserService.getAuthenticatedUser(principal);

        Account account = accountService.getAccountById(
                id,
                owner.getId()
        );

        return AccountResponse.from(account);
    }

    @GetMapping
    public List<AccountResponse> getAllAccounts(
            @AuthenticationPrincipal Object principal) {

        User owner = currentUserService.getAuthenticatedUser(principal);

        return accountService.getAllAccounts(owner.getId())
                .stream()
                .map(AccountResponse::from)
                .toList();
    }
}
