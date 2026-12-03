package com.porto.ciops.coa.pop.driftlens.assessment.service;

import com.porto.ciops.coa.pop.driftlens.assessment.repository.AssessmentRuleRepository;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

@Service
public class AssessmentRuleService {
    private final AssessmentRuleRepository repository;
    private final AdministrativeAuditService audit;

    public AssessmentRuleService(
            AssessmentRuleRepository repository, AdministrativeAuditService audit) {
        this.repository = repository;
        this.audit = audit;
    }

    @Transactional
    public UUID saveRule(AccessScope scope, UUID id, String name, JsonNode definition) {
        AssessmentEngine.validate(definition);
        if (definition.has("environmentId"))
            scope.requireEnvironment(UUID.fromString(definition.path("environmentId").asText()));
        if (id == null) {
            id = UUID.randomUUID();
            repository.insert(scope.tenantId(), id, name);
        }
        repository.lock(scope.tenantId(), id);
        repository.rename(scope.tenantId(), id, name);
        repository.appendVersion(scope.tenantId(), id, definition);
        audit.record(scope, "SAVE_ASSESSMENT_RULE", id);
        return id;
    }
}
