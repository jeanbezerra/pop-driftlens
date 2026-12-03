package com.porto.ciops.coa.pop.driftlens.shared.security.service;

import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.repository.AdministrativeAuditRepository;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

@Service
public class AdministrativeAuditService {
    private final AdministrativeAuditRepository repository;
    private final PayloadNormalizer sanitizer;

    public AdministrativeAuditService(
            AdministrativeAuditRepository repository, PayloadNormalizer sanitizer) {
        this.repository = repository;
        this.sanitizer = sanitizer;
    }

    public void record(AccessScope scope, String action, UUID resource) {
        record(scope, action, resource, Json.read("{}"));
    }

    public void record(AccessScope scope, String action, UUID resource, JsonNode details) {
        repository.insert(scope, action, resource, sanitizer.sanitize(details));
    }
}
