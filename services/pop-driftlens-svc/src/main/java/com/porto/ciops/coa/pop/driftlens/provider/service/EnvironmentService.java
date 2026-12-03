package com.porto.ciops.coa.pop.driftlens.provider.service;

import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentRuleInitializer;
import com.porto.ciops.coa.pop.driftlens.provider.repository.EnvironmentRepository;
import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class EnvironmentService {
    private final EnvironmentRepository repository;
    private final DestinationPolicy policy;
    private final AssessmentRuleInitializer rules;
    private final AdministrativeAuditService audit;

    public EnvironmentService(
            EnvironmentRepository repository,
            DestinationPolicy policy,
            AssessmentRuleInitializer rules,
            AdministrativeAuditService audit) {
        this.repository = repository;
        this.policy = policy;
        this.rules = rules;
        this.audit = audit;
    }

    @Transactional
    public UUID save(
            AccessScope scope,
            UUID id,
            String tenantName,
            String name,
            String url,
            String reference) {
        scope.requireEnvironment(id);
        policy.validate(url);
        if (!reference.matches("(env:[A-Z][A-Z0-9_]{0,100}|file:[a-zA-Z0-9_-]{1,100})"))
            throw new IllegalArgumentException();
        repository.insertTenantIfAbsent(scope.tenantId(), tenantName);
        rules.initialize(scope.tenantId());
        repository.insert(id, scope.tenantId(), name, url, reference);
        audit.record(scope, "CREATE_ENVIRONMENT", id);
        return id;
    }

    public List<Map<String, Object>> environments(AccessScope scope) {
        return repository.findAuthorized(scope);
    }

    public List<Map<String, Object>> providers() {
        return repository.findProviders();
    }
}
