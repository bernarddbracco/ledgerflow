package com.bracco.ledgerflow.marketdata.api;

import com.bracco.ledgerflow.marketdata.provider.tesouro.TreasuryDirectMarketDataAdapter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/imports")
public class MarketDataImportController {

    private final TreasuryDirectMarketDataAdapter treasuryDirect;
    private final String importToken;

    public MarketDataImportController(
            TreasuryDirectMarketDataAdapter treasuryDirect,
            @Value("${app.market-data.import-token:}") String importToken) {
        this.treasuryDirect = treasuryDirect;
        this.importToken = importToken == null ? "" : importToken.trim();
    }

    @PostMapping("/tesouro-direto")
    public ResponseEntity<?> importTreasuryDirect(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        if (importToken.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ApiMessage("Manual imports are disabled until MARKET_DATA_IMPORT_TOKEN is configured."));
        }
        if (providedToken == null || !MessageDigest.isEqual(
                importToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ApiMessage("Invalid import token."));
        }
        return ResponseEntity.ok(treasuryDirect.importLatest("manual-api"));
    }

    public record ApiMessage(String message) {
    }
}
