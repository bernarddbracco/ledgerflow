package com.bracco.ledgerflow.portfolio;

import com.bracco.ledgerflow.portfolio.dto.CreatePortfolioCashEntryRequest;
import com.bracco.ledgerflow.portfolio.dto.PortfolioCashLedgerEntryResponse;
import com.bracco.ledgerflow.portfolio.dto.PortfolioCashSnapshotResponse;
import com.bracco.ledgerflow.portfolio.dto.ReversePortfolioCashEntryRequest;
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
@RequestMapping("/api/portfolios/{portfolioId}")
public class PortfolioCashLedgerController {
    private final PortfolioCashLedgerService cashLedgerService;
    private final CurrentUserService currentUserService;

    public PortfolioCashLedgerController(
            PortfolioCashLedgerService cashLedgerService,
            CurrentUserService currentUserService) {
        this.cashLedgerService = cashLedgerService;
        this.currentUserService = currentUserService;
    }

    @PostMapping("/cash-ledger-entries")
    @ResponseStatus(HttpStatus.CREATED)
    public PortfolioCashLedgerEntryResponse createEntry(
            @PathVariable UUID portfolioId,
            @Valid @RequestBody CreatePortfolioCashEntryRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return cashLedgerService.createEntry(portfolioId, owner.getId(), request);
    }

    @PostMapping("/cash-ledger-entries/{entryId}/reversals")
    @ResponseStatus(HttpStatus.CREATED)
    public PortfolioCashLedgerEntryResponse reverseEntry(
            @PathVariable UUID portfolioId,
            @PathVariable UUID entryId,
            @Valid @RequestBody ReversePortfolioCashEntryRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return cashLedgerService.reverseEntry(portfolioId, entryId, owner.getId(), request);
    }

    @PostMapping("/cash-ledger-entries/{entryId}/corrections")
    @ResponseStatus(HttpStatus.CREATED)
    public PortfolioCashLedgerEntryResponse correctEntry(
            @PathVariable UUID portfolioId,
            @PathVariable UUID entryId,
            @Valid @RequestBody CreatePortfolioCashEntryRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return cashLedgerService.correctEntry(portfolioId, entryId, owner.getId(), request);
    }

    @GetMapping("/cash-ledger-entries")
    public List<PortfolioCashLedgerEntryResponse> getEntries(
            @PathVariable UUID portfolioId,
            @RequestParam(required = false) String currency,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return cashLedgerService.getEntries(portfolioId, owner.getId(), currency);
    }

    @GetMapping("/cash-history")
    public List<PortfolioCashSnapshotResponse> getCashHistory(
            @PathVariable UUID portfolioId,
            @RequestParam(required = false) String currency,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return cashLedgerService.getCashHistory(portfolioId, owner.getId(), currency);
    }
}
