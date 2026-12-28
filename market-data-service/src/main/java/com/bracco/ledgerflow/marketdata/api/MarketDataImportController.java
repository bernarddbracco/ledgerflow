package com.bracco.ledgerflow.marketdata.api;

import com.bracco.ledgerflow.marketdata.provider.bcb.BcbSgsODataAdapter;
import com.bracco.ledgerflow.marketdata.provider.b3.B3CotahistMarketDataAdapter;
import java.time.LocalDate;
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
    private final B3CotahistMarketDataAdapter b3Cotahist;
    private final String importToken;

    public MarketDataImportController(TreasuryDirectMarketDataAdapter treasuryDirect,
            CvmMarketDataAdapter cvm, BcbSgsODataAdapter bcbSgs, BlsCpiMarketDataAdapter blsCpi,
            B3CotahistMarketDataAdapter b3Cotahist,
            @Value("${app.market-data.import-token:}") String importToken) {
        this.treasuryDirect = treasuryDirect;
        this.cvm = cvm;
        this.bcbSgs = bcbSgs;
        this.blsCpi = blsCpi;
        this.b3Cotahist = b3Cotahist;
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

    @PostMapping("/b3-cotahist")
    public ResponseEntity<?> importB3Cotahist(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam(required = false) Integer year) {
        authorize(providedToken);
        return ResponseEntity.ok(b3Cotahist.importYear(
                year == null ? LocalDate.now().getYear() : year, "manual-api"));
    }

    @PostMapping("/b3-cotahist/daily")
    public ResponseEntity<?> importB3CotahistDaily(
            @RequestHeader(name = "X-Market-Data-Import-Token", required = false) String providedToken,
            @RequestParam(required = false) LocalDate date) {
        authorize(providedToken);
        return ResponseEntity.ok(b3Cotahist.importDaily(
                date == null ? LocalDate.now() : date, "manual-api"));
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
