package com.bracco.ledgerflow.instrument;

import com.bracco.ledgerflow.instrument.dto.InstrumentPriceResponse;
import com.bracco.ledgerflow.instrument.dto.InstrumentPriceAuditEntryResponse;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/instruments/{instrumentId}/prices")
public class InstrumentPriceController {

    private final InstrumentPriceService priceService;
    public InstrumentPriceController(InstrumentPriceService priceService) {
        this.priceService = priceService;
    }

    @GetMapping("/{priceId}/audit")
    public java.util.List<InstrumentPriceAuditEntryResponse> getAuditHistory(
            @PathVariable UUID instrumentId,
            @PathVariable UUID priceId) {
        return priceService.getAuditHistory(instrumentId, priceId);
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
