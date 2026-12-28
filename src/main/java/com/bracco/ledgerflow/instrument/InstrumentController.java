package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.instrument.dto.CreateInstrumentRequest;
import com.bracco.ledgerflow.instrument.dto.InstrumentResponse;
import com.bracco.ledgerflow.instrument.dto.UpdateInstrumentRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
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

@RestController
@RequestMapping("/api/instruments")
public class InstrumentController {

    private final InstrumentService instrumentService;

    public InstrumentController(InstrumentService instrumentService) {
        this.instrumentService = instrumentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InstrumentResponse create(@Valid @RequestBody CreateInstrumentRequest request) {
        if (request.assetClass() == AssetClass.FIXED_INCOME) {
            throw new IllegalArgumentException("Register fixed-income securities through the bond catalog endpoint");
        }
        return InstrumentResponse.from(instrumentService.create(
                request.code(), request.name(), request.assetClass(), request.currency(),
                request.isin(), request.issuer(), request.exchange(), request.maturityDate(),
                request.futuresPointValue(), request.fundType()));
    }

    @GetMapping
    public List<InstrumentResponse> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) AssetClass assetClass,
            @RequestParam(required = false) InstrumentStatus status) {
        return instrumentService.search(q, assetClass, status).stream()
                .map(InstrumentResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public InstrumentResponse getById(@PathVariable UUID id) {
        return InstrumentResponse.from(instrumentService.getById(id));
    }

    @PutMapping("/{id}")
    public InstrumentResponse update(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateInstrumentRequest request) {
        if (request.assetClass() == AssetClass.FIXED_INCOME) {
            throw new IllegalArgumentException("Manage fixed-income securities through the bond catalog endpoint");
        }
        return InstrumentResponse.from(instrumentService.update(
                id, request.code(), request.name(), request.assetClass(), request.currency(),
                request.isin(), request.issuer(), request.exchange(), request.maturityDate(),
                request.futuresPointValue(), request.fundType()));
    }

    @PatchMapping("/{id}/deactivate")
    public InstrumentResponse deactivate(@PathVariable UUID id) {
        return InstrumentResponse.from(instrumentService.deactivate(id));
    }

    @PatchMapping("/{id}/activate")
    public InstrumentResponse activate(@PathVariable UUID id) {
        return InstrumentResponse.from(instrumentService.activate(id));
    }
}
