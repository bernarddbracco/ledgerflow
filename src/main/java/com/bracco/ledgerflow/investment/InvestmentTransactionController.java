package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.investment.dto.CreateInvestmentTransactionRequest;
import com.bracco.ledgerflow.investment.dto.InvestmentTransactionResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/investment-transactions")
public class InvestmentTransactionController {

    private final InvestmentTransactionService transactionService;
    private final CurrentUserService currentUserService;

    public InvestmentTransactionController(
            InvestmentTransactionService transactionService,
            CurrentUserService currentUserService) {
        this.transactionService = transactionService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    public ResponseEntity<InvestmentTransactionResponse> create(
            @Valid @RequestBody CreateInvestmentTransactionRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        InvestmentTransactionResult result = transactionService.create(
                request.portfolioId(),
                request.instrumentId(),
                request.side(),
                request.quantity(),
                request.unitPrice(),
                request.fees(),
                request.tradeDate(),
                request.settlementDate(),
                owner,
                idempotencyKey,
                request.allocationMethod(),
                request.fixedIncomeTerms(),
                request.confirmedShortQuantity()
        );
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(InvestmentTransactionResponse.from(result.transaction()));
    }

    @GetMapping
    public Page<InvestmentTransactionResponse> getAll(
            @RequestParam(required = false) UUID portfolioId,
            @PageableDefault(size = 20, sort = "tradeDate", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return transactionService.getAll(owner.getId(), portfolioId, pageable)
                .map(InvestmentTransactionResponse::from);
    }

    @GetMapping("/{id}")
    public InvestmentTransactionResponse getById(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestmentTransactionResponse.from(transactionService.getById(id, owner.getId()));
    }
}
