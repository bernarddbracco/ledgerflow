package com.bracco.ledgerflow.investor;

import com.bracco.ledgerflow.investor.dto.CreateInvestorRequest;
import com.bracco.ledgerflow.investor.dto.InvestorResponse;
import com.bracco.ledgerflow.investor.dto.InvestorTaxSettingsRequest;
import com.bracco.ledgerflow.investor.dto.UpdateInvestorRequest;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/investors")
public class InvestorController {

    private final InvestorService investorService;
    private final CurrentUserService currentUserService;
    private final InvestorTaxSettingsService taxSettings;

    public InvestorController(InvestorService investorService, CurrentUserService currentUserService,
            InvestorTaxSettingsService taxSettings) {
        this.investorService = investorService;
        this.currentUserService = currentUserService;
        this.taxSettings = taxSettings;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InvestorResponse create(
            @Valid @RequestBody CreateInvestorRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        Investor investor = investorService.create(
                request.type(), request.name(), request.documentNumber(), request.email(), request.phone(),
                request.nationalityCountryCode(), request.taxResidenceCountryCode(), request.taxResidencyStatus(), request.foreignTaxId(),
                request.foreignTaxIdCountryCode(), request.taxJurisdictionStatus(), request.nonResidentRegime(),
                request.brazilianRepresentativeName(), request.brazilianCustodianName(),
                request.brazilianSettlementBankName(), request.brazilianRegistrationReference(),
                request.taxDocumentationReference(), request.legalEntityType(), request.brazilianTaxRegime(), request.taxTreatyBenefitClaimed(), request.taxProfileEffectiveFrom(), owner);
        return InvestorResponse.from(investor);
    }

    @GetMapping
    public List<InvestorResponse> getAll(
            @RequestParam(required = false) InvestorStatus status,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return investorService.getAll(owner.getId(), status).stream()
                .map(InvestorResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public InvestorResponse getById(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestorResponse.from(investorService.getById(id, owner.getId()));
    }

    @PutMapping("/{id}")
    public InvestorResponse update(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateInvestorRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestorResponse.from(investorService.update(
                id, request.type(), request.name(), request.documentNumber(), request.email(), request.phone(),
                request.nationalityCountryCode(), request.taxResidenceCountryCode(), request.taxResidencyStatus(), request.foreignTaxId(),
                request.foreignTaxIdCountryCode(), request.taxJurisdictionStatus(), request.nonResidentRegime(),
                request.brazilianRepresentativeName(), request.brazilianCustodianName(),
                request.brazilianSettlementBankName(), request.brazilianRegistrationReference(),
                request.taxDocumentationReference(), request.legalEntityType(), request.brazilianTaxRegime(), request.taxTreatyBenefitClaimed(), request.taxProfileEffectiveFrom(),
                owner.getId()));
    }

    @GetMapping("/{id}/tax-settings")
    public List<java.util.Map<String, Object>> taxSettingsHistory(
            @PathVariable UUID id, @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return taxSettings.history(id, owner.getId());
    }

    @PostMapping("/{id}/tax-settings")
    @ResponseStatus(HttpStatus.CREATED)
    public java.util.Map<String, Object> addTaxSettings(
            @PathVariable UUID id, @Valid @RequestBody InvestorTaxSettingsRequest request,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return taxSettings.schedule(id, owner.getId(), request.incomeTaxEnabled(), request.iofEnabled(),
                request.effectiveFrom(), request.effectiveTo(), request.reason(), request.evidenceReference());
    }

    @PatchMapping("/{id}/archive")
    public InvestorResponse archive(
            @PathVariable UUID id,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        return InvestorResponse.from(investorService.archive(id, owner.getId()));
    }
}
