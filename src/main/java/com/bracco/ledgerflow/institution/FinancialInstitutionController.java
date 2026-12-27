package com.bracco.ledgerflow.institution;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/institutions")
public class FinancialInstitutionController {
    private final FinancialInstitutionService service;

    public FinancialInstitutionController(FinancialInstitutionService service) {
        this.service = service;
    }

    @GetMapping
    public List<FinancialInstitutionResponse> list(@RequestParam(required = false) String q) {
        return service.list(q).stream().map(FinancialInstitutionResponse::from).toList();
    }
}
