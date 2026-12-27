package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.instrument.dto.CreateInstrumentPriceRequest;
import com.bracco.ledgerflow.instrument.dto.InstrumentPriceResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/instruments/{instrumentId}/prices")
public class InstrumentPriceController {

    private final InstrumentPriceService priceService;

    public InstrumentPriceController(InstrumentPriceService priceService) {
        this.priceService = priceService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InstrumentPriceResponse create(
            @PathVariable UUID instrumentId,
            @Valid @RequestBody CreateInstrumentPriceRequest request) {
        return InstrumentPriceResponse.from(priceService.createManual(
                instrumentId,
                request.price(),
                request.currency(),
                request.source(),
                request.priceType(),
                request.manualReason(),
                request.effectiveAt()));
    }

    @GetMapping("/latest")
    public InstrumentPriceResponse getLatest(@PathVariable UUID instrumentId) {
        return InstrumentPriceResponse.from(priceService.getLatest(instrumentId));
    }

    @GetMapping
    public Page<InstrumentPriceResponse> getHistory(
            @PathVariable UUID instrumentId,
            @PageableDefault(size = 20, sort = "effectiveAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return priceService.getHistory(instrumentId, pageable).map(InstrumentPriceResponse::from);
    }
}
