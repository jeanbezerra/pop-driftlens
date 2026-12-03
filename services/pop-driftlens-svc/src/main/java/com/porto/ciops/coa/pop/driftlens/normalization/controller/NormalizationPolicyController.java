package com.porto.ciops.coa.pop.driftlens.normalization.controller;

import com.porto.ciops.coa.pop.driftlens.normalization.model.NormalizationPolicy;
import com.porto.ciops.coa.pop.driftlens.normalization.service.NormalizationPolicyService;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/normalization-policies/{domain}")
public class NormalizationPolicyController {
    private final CurrentAccessScope accessScope;

    private final NormalizationPolicyService service;

    public NormalizationPolicyController(
            NormalizationPolicyService service, CurrentAccessScope accessScope) {
        this.accessScope = accessScope;
        this.service = service;
    }

    @GetMapping
    public Object list(@PathVariable DomainType domain) {
        return service.list(accessScope.current(), domain);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Object create(@PathVariable DomainType domain, @RequestBody NormalizationPolicy policy) {
        return Map.of("id", service.create(accessScope.current(), domain, policy));
    }
}
