package com.bracco.ledgerflow.outbox;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated operational endpoints for inspecting and replaying quarantined market prices.
 * All /api routes require an authenticated LedgerFlow session.
 */
@RestController
@RequestMapping("/api/market-data/unmatched-prices")
public class UnmatchedMarketPriceEventController {

    private final UnmatchedMarketPriceEventService service;

    public UnmatchedMarketPriceEventController(UnmatchedMarketPriceEventService service) {
        this.service = service;
    }

    @GetMapping
    public List<UnmatchedMarketPriceEventSummary> findPending() {
        return service.findPending();
    }

    @PostMapping("/{eventId}/replay")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void replay(
            @PathVariable UUID eventId,
            @RequestParam(defaultValue = "false") boolean confirmIdentifierMatch) {
        service.replay(eventId, confirmIdentifierMatch);
    }
}
