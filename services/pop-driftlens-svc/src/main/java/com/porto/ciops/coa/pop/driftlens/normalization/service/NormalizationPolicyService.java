package com.porto.ciops.coa.pop.driftlens.normalization.service;

import com.porto.ciops.coa.pop.driftlens.normalization.model.NormalizationPolicy;
import com.porto.ciops.coa.pop.driftlens.normalization.repository.NormalizationPolicyRepository;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class NormalizationPolicyService {

    private final NormalizationPolicyRepository repository;

    private final AdministrativeAuditService audit;

    public NormalizationPolicyService(
            NormalizationPolicyRepository repository, AdministrativeAuditService audit) {
        this.repository = repository;
        this.audit = audit;
    }

    @Transactional
    public UUID create(AccessScope a, DomainType domain, NormalizationPolicy policy) {
        if (policy.version() == null
                || !policy.version().matches("[a-zA-Z0-9._-]{1,64}")
                || policy.included() == null
                || policy.excluded() == null) throw new IllegalArgumentException();
        for (var paths :
                List.of(
                        policy.included(),
                        policy.excluded(),
                        policy.timestampPaths(),
                        policy.unorderedPaths()))
            if (paths.size() > 200
                    || paths.stream().anyMatch(p -> !p.startsWith("/") || p.length() > 1000))
                throw new IllegalArgumentException();
        UUID id = UUID.randomUUID();
        repository.insert(id, a.tenantId(), domain, policy);
        audit.record(a, "CREATE_NORMALIZATION_POLICY", id);
        return id;
    }

    public List<Map<String, Object>> list(AccessScope scope, DomainType domain) {
        return repository.findByDomain(scope.tenantId(), domain);
    }

    public NormalizationPolicy current(UUID tenant, DomainType domain) {
        return repository
                .findCurrent(tenant, domain)
                .orElse(new NormalizationPolicy("default", Set.of(), Set.of()));
    }
}
