package com.bracco.ledgerflow.marketdata.api;

import com.bracco.ledgerflow.marketdata.provider.bcb.BcbSgsODataAdapter;
import com.bracco.ledgerflow.marketdata.provider.bls.BlsCpiMarketDataAdapter;
import com.bracco.ledgerflow.marketdata.provider.cvm.CvmMarketDataAdapter;
import com.bracco.ledgerflow.marketdata.provider.tesouro.TreasuryDirectMarketDataAdapter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/imports")
public class MarketDataImportController {

    private final TreasuryDirectMarketDataAdapter treasuryDirect;
    private final CvmMarketDataAdapter cvm;
    private final BcbSgsODataAdapter bcbSgs;
    private final BlsCpiMarketDataAdapter blsCpi;
    private final String importToken;

    public MarketDataImportController(TreasuryDirectMarketDataAdapter treasuryDirect,
            CvmMarketDataAdapter cvm, BcbSgsODataAdapter bcbSgs, BlsCpiMarketDataAdapter blsCpi,
            @Value("${app.market-data.import-token:}") String importToken) {
        this.treasuryDirect = treasuryDirect;
        this.cvm = cvm;
        this.bcbSgs = bcbSgs;
        this.blsCpi = blsCpi;
        this.importToken = importToken == null ? "" : importToken.trim();
    }

    @PostMapping("/tesouro-direto")
    public ResponseEntity<?> importTreasuryDirect(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(treasuryDirect.importLatest("manual-api"));
    }

    @PostMapping("/cvm")
    public ResponseEntity<?> importCvm(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(cvm.importLatest("manual-api"));
    }

    @PostMapping("/bcb-sgs")
    public ResponseEntity<?> importBcbRecent(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam(defaultValue = "90") int lookbackDays) {
        authorize(providedToken);
        return ResponseEntity.ok(bcbSgs.importRecent(lookbackDays, "manual-api"));
    }

    @PostMapping("/bcb-sgs/history")
    public ResponseEntity<?> importBcbHistory(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(bcbSgs.importHistory("manual-api"));
    }

    @PostMapping("/bls-cpi")
    public ResponseEntity<?> importBlsCpi(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken) {
        authorize(providedToken);
        return ResponseEntity.ok(blsCpi.importLatestTenYears("manual-api"));
    }

    private void authorize(String providedToken) {
        if (importToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Manual imports require MARKET_DATA_IMPORT_TOKEN to be configured");
        }
        if (providedToken == null || !MessageDigest.isEqual(
                importToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid import token");
        }
    }
}
