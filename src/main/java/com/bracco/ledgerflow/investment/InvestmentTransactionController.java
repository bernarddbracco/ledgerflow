package com.bracco.ledgerflow.investment;

import com.bracco.ledgerflow.investment.dto.CreateInvestmentTransactionRequest;
import com.bracco.ledgerflow.investment.dto.CorrectInvestmentTransactionRequest;
import com.bracco.ledgerflow.investment.dto.CorrectInvestmentTransactionResponse;
import com.bracco.ledgerflow.investment.dto.CancelInvestmentTransactionRequest;
import com.bracco.ledgerflow.investment.dto.CancelInvestmentTransactionResponse;
import com.bracco.ledgerflow.investment.dto.InvestmentTransactionAuditEntryResponse;
import com.bracco.ledgerflow.investment.dto.InvestmentTransactionResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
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
import org.springframework.transaction.annotation.Transactional;

@RestController
@RequestMapping("/api/investment-transactions")
public class InvestmentTransactionController {

    private final InvestmentTransactionService transactionService;
    private final CurrentUserService currentUserService;
    private final InvestmentTransactionCorrectionService correctionService;
    private final JdbcTemplate jdbc;
    private final InvestmentTaxCalculationService taxCalculationService;

    public InvestmentTransactionController(
            InvestmentTransactionService transactionService,
            CurrentUserService currentUserService,
            InvestmentTransactionCorrectionService correctionService,
            JdbcTemplate jdbc,
            InvestmentTaxCalculationService taxCalculationService) {
        this.transactionService = transactionService;
        this.currentUserService = currentUserService;
        this.correctionService = correctionService;
        this.jdbc = jdbc;
        this.taxCalculationService = taxCalculationService;
    }

    @PostMapping
    @Transactional
    public ResponseEntity<InvestmentTransactionResponse> create(
            @Valid @RequestBody CreateInvestmentTransactionRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestParam(defaultValue = "false") boolean cancelLaterTransactions,
            @RequestParam(required = false) String cascadeCancellationReason,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        if (request.side() == InvestmentTransactionSide.SELL
                && (request.manualIncomeTaxAmount() != null || request.manualIofAmount() != null)
                && (request.manualTaxReason() == null || request.manualTaxReason().isBlank())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A reason is required when manually reporting tax amounts");
        }
        InvestmentTaxCalculationService.TaxCalculation taxCalculation = null;
        if (request.side() == InvestmentTransactionSide.SELL) {
            taxCalculation = taxCalculationService.calculateFixedIncomeSale(
                    owner.getId(), request.portfolioId(), request.instrumentId(), request.quantity(),
                    request.unitPrice(), request.fees(), request.tradeDate(), request.taxRegime(), request.allocationMethod());
        }
        InvestmentTransactionResult result = transactionService.createWithAccount(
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
                null,
                request.confirmedShortQuantity(),
                request.accountId(),
                cancelLaterTransactions,
                cascadeCancellationReason
        );
        if (!result.replayed() && request.side() == InvestmentTransactionSide.SELL
                && ((taxCalculation != null && taxCalculation.available())
                    || request.manualIncomeTaxAmount() != null || request.manualIofAmount() != null)) {
            Integer version = jdbc.queryForObject(
                    "SELECT COALESCE(MAX(version_number), 0) + 1 FROM investment_transaction_tax_entries WHERE investment_transaction_id = ?",
                    Integer.class, result.transaction().getId());
            jdbc.update("""
                    INSERT INTO investment_transaction_tax_entries
                    (id, investment_transaction_id, owner_id, version_number,
                     calculated_income_tax_amount, calculated_iof_amount, calculation_details, income_tax_regime,
                     manual_income_tax_amount, manual_iof_amount, reason, evidence_reference)
                    VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?, ?)
                    """, java.util.UUID.randomUUID(), result.transaction().getId(), owner.getId(), version,
                    taxCalculation != null ? taxCalculation.incomeTax() : null,
                    taxCalculation != null ? taxCalculation.iof() : null,
                    taxCalculation != null ? taxCalculation.details() : null,
                    taxCalculation != null ? taxCalculation.taxRegime() : request.taxRegime(),
                    request.manualIncomeTaxAmount(), request.manualIofAmount(),
                    request.manualTaxReason(), request.taxEvidenceReference());
        }
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(InvestmentTransactionResponse.from(result.transaction()));
    }

    @org.springframework.web.bind.annotation.PutMapping("/{id}/corrections")
    @Transactional
    public CorrectInvestmentTransactionResponse correct(
            @PathVariable UUID id,
            @Valid @RequestBody CorrectInvestmentTransactionRequest request,
            @RequestParam(defaultValue = "false") boolean cancelLaterTransactions,
            @RequestParam(required = false) String cascadeCancellationReason,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        if ((request.manualIncomeTaxAmount() != null || request.manualIofAmount() != null || request.clearManualTaxOverride())
                && request.reason().isBlank()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A reason is required when manually correcting tax amounts");
        }
        java.util.List<java.util.Map<String, Object>> previousAssessments = jdbc.queryForList("""
                SELECT calculated_income_tax_amount, calculated_iof_amount, calculation_details, income_tax_regime
                  FROM investment_transaction_tax_entries
                 WHERE investment_transaction_id = ? AND owner_id = ?
                 ORDER BY version_number DESC LIMIT 1
                """, id, owner.getId());
        CorrectInvestmentTransactionResponse response = correctionService.correct(id, owner.getId(), request,
                cancelLaterTransactions, cascadeCancellationReason);
        java.util.Map<String, Object> previous = previousAssessments.isEmpty()
                ? java.util.Map.of() : previousAssessments.getFirst();
        boolean hasPreviousTaxAssessment = !previousAssessments.isEmpty();
        InvestmentTaxCalculationService.TaxCalculation recalculated = request.side() == InvestmentTransactionSide.SELL
                ? taxCalculationService.calculateFromTransactionAllocations(
                        owner.getId(), id, request.tradeDate(), request.quantity(), request.unitPrice(),
                        request.fees(), (String) previous.get("income_tax_regime"))
                : InvestmentTaxCalculationService.TaxCalculation.unavailable(
                        null, "Corrected operation is not a sale.");
        boolean hasManualTaxChange = request.manualIncomeTaxAmount() != null
                || request.manualIofAmount() != null || request.clearManualTaxOverride();
        if (request.side() == InvestmentTransactionSide.SELL
                && (recalculated.available() || hasManualTaxChange || hasPreviousTaxAssessment)
                || request.side() != InvestmentTransactionSide.SELL && hasPreviousTaxAssessment) {
            Integer version = jdbc.queryForObject(
                    "SELECT COALESCE(MAX(version_number), 0) + 1 FROM investment_transaction_tax_entries WHERE investment_transaction_id = ?",
                    Integer.class, id);
            String calculationDetails = recalculated.available()
                    ? recalculated.details()
                    : "{\"warning\":\"" + (recalculated.warning() == null
                            ? "Tax estimate is unavailable after this correction." : recalculated.warning().replace("\"", "'")) + "\"}";
            jdbc.update("""
                    INSERT INTO investment_transaction_tax_entries
                    (id, investment_transaction_id, owner_id, version_number,
                     calculated_income_tax_amount, calculated_iof_amount, calculation_details, income_tax_regime,
                     manual_income_tax_amount, manual_iof_amount, reason, evidence_reference)
                    VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), id, owner.getId(), version,
                    recalculated.available() ? recalculated.incomeTax() : null,
                    recalculated.available() ? recalculated.iof() : null,
                    calculationDetails, recalculated.available() ? recalculated.taxRegime()
                            : previous.get("income_tax_regime"),
                    request.clearManualTaxOverride() ? null : request.manualIncomeTaxAmount(),
                    request.clearManualTaxOverride() ? null : request.manualIofAmount(),
                    request.reason(), request.taxEvidenceReference());
        }
        return response;
    }

    @PostMapping("/{id}/cancellations")
    public CancelInvestmentTransactionResponse cancel(
            @PathVariable UUID id,
            @Valid @RequestBody CancelInvestmentTransactionRequest request,
            @RequestParam(defaultValue = "false") boolean cancelLaterTransactions,
            @RequestParam(required = false) String cascadeCancellationReason,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return correctionService.cancel(id, owner.getId(), request,
                cancelLaterTransactions, cascadeCancellationReason);
    }

    @GetMapping("/{id}/audit")
    public java.util.List<InvestmentTransactionAuditEntryResponse> getAuditHistory(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return correctionService.getAuditHistory(id, owner.getId());
    }

    @GetMapping
    public Page<InvestmentTransactionResponse> getAll(
            @RequestParam(required = false) UUID portfolioId,
            @PageableDefault(size = 20, sort = "tradeDate", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return transactionService.getAll(owner.getId(), portfolioId, pageable)
                .map(transaction -> enrichTaxAssessment(InvestmentTransactionResponse.from(transaction), owner.getId()));
    }


    private InvestmentTransactionResponse enrichTaxAssessment(InvestmentTransactionResponse response, UUID ownerId) {
        java.util.List<java.util.Map<String, Object>> rows = jdbc.queryForList("""
                SELECT calculated_income_tax_amount, calculated_iof_amount,
                       manual_income_tax_amount, manual_iof_amount
                  FROM investment_transaction_tax_entries
                 WHERE investment_transaction_id = ? AND owner_id = ?
                 ORDER BY version_number DESC LIMIT 1
                """, response.id(), ownerId);
        if (rows.isEmpty()) return response;
        java.util.Map<String, Object> tax = rows.getFirst();
        return response.withTaxAssessment(
                (java.math.BigDecimal) tax.get("calculated_income_tax_amount"),
                (java.math.BigDecimal) tax.get("calculated_iof_amount"),
                (java.math.BigDecimal) tax.get("manual_income_tax_amount"),
                (java.math.BigDecimal) tax.get("manual_iof_amount"));
    }

    @GetMapping("/{id}/tax-assessments")
    public java.util.List<java.util.Map<String, Object>> getTaxAssessments(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        Boolean owned = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM investment_transactions
                 WHERE id = ? AND owner_id = ?)
                """, Boolean.class, id, owner.getId());
        if (!Boolean.TRUE.equals(owned)) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Investment transaction not found");
        }
        return jdbc.queryForList("""
                SELECT version_number AS "version",
                       calculated_income_tax_amount AS "calculatedIncomeTaxAmount",
                       calculated_iof_amount AS "calculatedIofAmount",
                       manual_income_tax_amount AS "manualIncomeTaxAmount",
                       manual_iof_amount AS "manualIofAmount",
                       income_tax_regime AS "incomeTaxRegime",
                       reason, evidence_reference AS "evidenceReference",
                       created_at AS "createdAt"
                  FROM investment_transaction_tax_entries
                 WHERE investment_transaction_id = ? AND owner_id = ?
                 ORDER BY version_number DESC
                """, id, owner.getId());
    }

    @GetMapping("/{id}")
    public InvestmentTransactionResponse getById(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return enrichTaxAssessment(InvestmentTransactionResponse.from(transactionService.getById(id, owner.getId())), owner.getId());
    }
}
