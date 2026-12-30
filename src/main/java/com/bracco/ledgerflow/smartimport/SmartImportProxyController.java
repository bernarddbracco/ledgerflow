package com.bracco.ledgerflow.smartimport;

import com.bracco.ledgerflow.portfolio.PortfolioNotFoundException;
import com.bracco.ledgerflow.portfolio.PortfolioRepository;
import com.bracco.ledgerflow.user.CurrentUserService;
import com.bracco.ledgerflow.user.User;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Authenticated, owner-scoped proxy from LedgerFlow Core to the private Smart Import service. */
@RestController
@RequestMapping("/api/smart-import")
public class SmartImportProxyController {

    private static final long MAX_FILE_BYTES = 15L * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png",
            "image/webp",
            "text/csv",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final SmartImportClient smartImportClient;
    private final CurrentUserService currentUserService;
    private final PortfolioRepository portfolioRepository;

    public SmartImportProxyController(
            SmartImportClient smartImportClient,
            CurrentUserService currentUserService,
            PortfolioRepository portfolioRepository) {
        this.smartImportClient = smartImportClient;
        this.currentUserService = currentUserService;
        this.portfolioRepository = portfolioRepository;
    }

    @PostMapping(value = "/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> analyze(
            @RequestParam UUID portfolioId,
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal Object principal) {
        User owner = currentUserService.getAuthenticatedUser(principal);
        portfolioRepository.findByIdAndOwnerId(portfolioId, owner.getId())
                .orElseThrow(() -> new PortfolioNotFoundException(portfolioId));

        if (!smartImportClient.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Smart Import is not configured on the Core API.");
        }
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a non-empty financial document.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "The selected document exceeds the 15 MiB Smart Import limit.");
        }

        String contentType = file.getContentType() == null ? "" : file.getContentType().split(";")[0].trim().toLowerCase();
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Supported files are PDF, JPEG, PNG, WebP, CSV and XLSX.");
        }

        try {
            Object result = smartImportClient.analyze(
                    file.getResource(), file.getOriginalFilename(),
                    MediaType.parseMediaType(contentType));
            return ResponseEntity.ok(result);
        } catch (RestClientResponseException exception) {
            return ResponseEntity.status(exception.getStatusCode())
                    .body(Map.of("message", exception.getResponseBodyAsString().isBlank()
                            ? "Smart Import rejected the document." : exception.getResponseBodyAsString()));
        } catch (ResourceAccessException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Smart Import service is temporarily unreachable.", exception);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage(), exception);
        }
    }
}
