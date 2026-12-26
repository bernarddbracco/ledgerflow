
package com.bracco.ledgerflow.account;

import com.bracco.ledgerflow.account.dto.AccountResponse;
import com.bracco.ledgerflow.account.dto.CreateAccountRequest;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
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
            @AuthenticationPrincipal OidcUser oidcUser) {

        User owner = currentUserService.getOrCreateUser(oidcUser);

        Account account = accountService.createAccount(
                request.accountNumber(),
                request.accountHolder(),
                request.initialBalance(),
                owner
        );

        return AccountResponse.from(account);
    }

    @GetMapping("/{id}")
    public AccountResponse getAccount(
            @PathVariable UUID id,
            @AuthenticationPrincipal OidcUser oidcUser) {

        User owner = currentUserService.getOrCreateUser(oidcUser);

        Account account = accountService.getAccountById(
                id,
                owner.getId()
        );

        return AccountResponse.from(account);
    }

    @GetMapping
    public List<AccountResponse> getAllAccounts(
            @AuthenticationPrincipal OidcUser oidcUser) {

        User owner = currentUserService.getOrCreateUser(oidcUser);

        return accountService.getAllAccounts(owner.getId())
                .stream()
                .map(AccountResponse::from)
                .toList();
    }
}
