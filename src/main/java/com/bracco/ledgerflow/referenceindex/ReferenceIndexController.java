package com.bracco.ledgerflow.referenceindex;

import com.bracco.ledgerflow.referenceindex.dto.CreateReferenceIndexObservationRequest;
import com.bracco.ledgerflow.referenceindex.dto.CreateReferenceIndexRequest;
import com.bracco.ledgerflow.referenceindex.dto.ReferenceIndexObservationResponse;
import com.bracco.ledgerflow.referenceindex.dto.ReferenceIndexResponse;
import com.bracco.ledgerflow.user.CurrentUserService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reference-indices")
public class ReferenceIndexController {
    private final ReferenceIndexService service;
    private final CurrentUserService currentUserService;

    public ReferenceIndexController(ReferenceIndexService service, CurrentUserService currentUserService) {
        this.service = service;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public List<ReferenceIndexResponse> list(@AuthenticationPrincipal Object principal) {
        currentUserService.getAuthenticatedUser(principal);
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReferenceIndexResponse create(
            @Valid @RequestBody CreateReferenceIndexRequest request,
            @AuthenticationPrincipal Object principal) {
        currentUserService.getAuthenticatedUser(principal);
        return service.create(request);
    }

    @GetMapping("/{indexId}/observations")
    public List<ReferenceIndexObservationResponse> observations(
            @PathVariable UUID indexId,
            @AuthenticationPrincipal Object principal) {
        var user = currentUserService.getAuthenticatedUser(principal);
        return service.observations(indexId, user.getId());
    }

    @PostMapping("/{indexId}/observations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferenceIndexObservationResponse addObservation(
            @PathVariable UUID indexId,
            @Valid @RequestBody CreateReferenceIndexObservationRequest request,
            @AuthenticationPrincipal Object principal) {
        var user = currentUserService.getAuthenticatedUser(principal);
        return service.addObservation(indexId, user.getId(), request);
    }

    @PutMapping("/{indexId}/observations/{observationId}")
    public ReferenceIndexObservationResponse updateObservation(
            @PathVariable UUID indexId, @PathVariable UUID observationId,
            @Valid @RequestBody CreateReferenceIndexObservationRequest request,
            @AuthenticationPrincipal Object principal) {
        var user = currentUserService.getAuthenticatedUser(principal);
        return service.updateObservation(indexId, user.getId(), observationId, request);
    }

    @DeleteMapping("/{indexId}/observations/{observationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteObservation(@PathVariable UUID indexId, @PathVariable UUID observationId,
            @AuthenticationPrincipal Object principal) {
        var user = currentUserService.getAuthenticatedUser(principal);
        service.deleteObservation(indexId, user.getId(), observationId);
    }
}
