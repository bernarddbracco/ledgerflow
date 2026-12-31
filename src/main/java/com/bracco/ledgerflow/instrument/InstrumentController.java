package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.instrument.dto.CreateInstrumentRequest;
import com.bracco.ledgerflow.instrument.dto.InstrumentResponse;
import com.bracco.ledgerflow.instrument.dto.UpdateInstrumentRequest;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.outbox.UnmatchedMarketPriceEventReplayCoordinator;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import java.util.LinkedHashMap;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.http.HttpStatus;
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
import org.springframework.jdbc.core.JdbcTemplate;

@RestController
@RequestMapping("/api/instruments")
public class InstrumentController {

    private final InstrumentService instrumentService;
    private final PersonalInstrumentNameService personalNames;
    private final CurrentUserService currentUser;
    private final JdbcTemplate jdbc;
    private final UnmatchedMarketPriceEventReplayCoordinator unmatchedPriceReplay;

    public InstrumentController(InstrumentService instrumentService, PersonalInstrumentNameService personalNames,
            CurrentUserService currentUser, JdbcTemplate jdbc,
            UnmatchedMarketPriceEventReplayCoordinator unmatchedPriceReplay) {
        this.instrumentService = instrumentService;
        this.personalNames = personalNames;
        this.currentUser = currentUser;
        this.jdbc = jdbc;
        this.unmatchedPriceReplay = unmatchedPriceReplay;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InstrumentResponse create(@Valid @RequestBody CreateInstrumentRequest request, @AuthenticationPrincipal Object principal) {
        if (request.assetClass() == AssetClass.FIXED_INCOME) throw new IllegalArgumentException("Register fixed-income securities through the bond catalog endpoint");
        UUID userId = currentUser.getAuthenticatedUser(principal).getId();
        var created = instrumentService.create(
                request.code(), request.name(), request.assetClass(), request.currency(),
                request.isin(), request.issuer(), request.exchange(), request.maturityDate(),
                request.futuresPointValue(), request.fundType());
        created = instrumentService.updateFundDomicile(created.getId(), request.fundDomicile(), userId);
        applyIssuer(request.issuerId(), created.getId());
        applyCvmCnpj(request.cvmCnpj(), created.getId(), request.assetClass());
        unmatchedPriceReplay.replayForIdentifiers(java.util.Arrays.asList(request.code(), request.isin()));
        return InstrumentResponse.from(created, personalNames.get(userId, created.getId()).orElse(null),
                instrumentService.isEditableByUser(created.getId(), userId));
    }

    @GetMapping
    public List<InstrumentResponse> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) AssetClass assetClass,
            @RequestParam(required = false) InstrumentStatus status,
            @AuthenticationPrincipal Object principal) {
        UUID userId = currentUser.getAuthenticatedUser(principal).getId();
        var results = new LinkedHashMap<UUID, InvestmentInstrument>();
        instrumentService.search(q, assetClass, status).forEach(item -> results.put(item.getId(), item));
        if (q != null && !q.isBlank()) {
            var effectiveStatus = status == null ? InstrumentStatus.ACTIVE : status;
            for (UUID id : personalNames.matchingIds(userId, q.trim())) {
                var item = instrumentService.getById(id);
                if (item.getStatus() == effectiveStatus && (assetClass == null || item.getAssetClass() == assetClass)) {
                    results.putIfAbsent(id, item);
                }
            }
        }
        var names = personalNames.forInstruments(userId, results.keySet());
        var sharedIds = instrumentService.findSharedInstrumentIds(results.keySet(), userId);
        return results.values().stream().map(item -> InstrumentResponse.from(
                item, names.get(item.getId()), !sharedIds.contains(item.getId()))).toList();
    }

    @GetMapping("/{id}")
    public InstrumentResponse getById(@PathVariable UUID id, @AuthenticationPrincipal Object principal) {
        UUID userId = currentUser.getAuthenticatedUser(principal).getId();
        return InstrumentResponse.from(instrumentService.getById(id), personalNames.get(userId, id).orElse(null),
                instrumentService.isEditableByUser(id, userId));
    }

    @PutMapping("/{id}")
    public InstrumentResponse update(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateInstrumentRequest request,
            @AuthenticationPrincipal Object principal) {
        UUID userId = currentUser.getAuthenticatedUser(principal).getId();
        var official = instrumentService.getById(id);
        if (official.getAssetClass() == AssetClass.FIXED_INCOME || request.assetClass() == AssetClass.FIXED_INCOME) throw new IllegalArgumentException("Manage fixed-income securities through the bond catalog endpoint");
        var updated = instrumentService.updateForUser(
                id, request.code(), request.name(), request.assetClass(), request.currency(),
                request.isin(), request.issuer(), request.exchange(), request.maturityDate(),
                request.futuresPointValue(), request.fundType(), userId);
        updated = instrumentService.updateFundDomicile(updated.getId(), request.fundDomicile(), userId);
        applyIssuer(request.issuerId(), id);
        applyCvmCnpj(request.cvmCnpj(), id, request.assetClass());
        unmatchedPriceReplay.replayForIdentifiers(java.util.Arrays.asList(request.code(), request.isin()));
        return InstrumentResponse.from(updated, personalNames.get(userId, id).orElse(null), true);
    }

    private void applyCvmCnpj(String cnpj, UUID instrumentId, AssetClass assetClass) {
        if (cnpj == null || cnpj.isBlank()) return;
        if (assetClass != AssetClass.INVESTMENT_FUND && assetClass != AssetClass.ETF
                && assetClass != AssetClass.REAL_ESTATE_FUND) {
            throw new IllegalArgumentException("CNPJ can only be assigned to fund instruments");
        }
        String normalized = cnpj.replaceAll("\\D", "");
        if (!normalized.matches("[0-9]{14}")) {
            throw new IllegalArgumentException("CNPJ must contain 14 digits");
        }
        jdbc.update("UPDATE public.investment_instruments SET cvm_cnpj = ? WHERE id = ?", normalized, instrumentId);
    }

    private void applyIssuer(UUID issuerId, UUID instrumentId) {
        if (issuerId == null) {
            jdbc.update("UPDATE public.investment_instruments SET issuer_id = NULL WHERE id = ?", instrumentId);
            return;
        }
        String issuerName = jdbc.queryForObject("SELECT name FROM public.issuers WHERE id = ?", String.class, issuerId);
        jdbc.update("UPDATE public.investment_instruments SET issuer_id = ?, issuer = ? WHERE id = ?",
                issuerId, issuerName, instrumentId);
    }

    @PatchMapping("/{id}/deactivate")
    public InstrumentResponse deactivate(@PathVariable UUID id) {
        return InstrumentResponse.from(instrumentService.deactivate(id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID id) {
        instrumentService.deactivate(id);
    }

    @PatchMapping("/{id}/activate")
    public InstrumentResponse activate(@PathVariable UUID id) {
        return InstrumentResponse.from(instrumentService.activate(id));
    }
}
