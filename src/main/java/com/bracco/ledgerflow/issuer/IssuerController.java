package com.bracco.ledgerflow.issuer;

import com.bracco.ledgerflow.issuer.dto.CreateIssuerRequest;
import com.bracco.ledgerflow.issuer.dto.IssuerResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/issuers")
public class IssuerController {
    private final IssuerService service;

    public IssuerController(IssuerService service) { this.service = service; }

    @GetMapping
    public List<IssuerResponse> search(@RequestParam(required = false) String q) {
        return service.search(q).stream().map(IssuerResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IssuerResponse create(@Valid @RequestBody CreateIssuerRequest request) {
        return IssuerResponse.from(service.create(request));
    }
}