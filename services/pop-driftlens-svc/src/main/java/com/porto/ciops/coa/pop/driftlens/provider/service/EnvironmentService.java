package com.porto.ciops.coa.pop.driftlens.provider.service;

import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentRuleInitializer;
import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderCollectionCatalog;
import com.porto.ciops.coa.pop.driftlens.provider.repository.EnvironmentRepository;
import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EnvironmentService {
  private final EnvironmentRepository repository;
  private final DestinationPolicy policy;
  private final AssessmentRuleInitializer rules;
  private final AdministrativeAuditService audit;
  private final ProviderCollectionCatalog collectionCatalog;
  private final com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService credentials;

  public EnvironmentService(
      EnvironmentRepository repository,
      DestinationPolicy policy,
      AssessmentRuleInitializer rules,
      AdministrativeAuditService audit,
      ProviderCollectionCatalog collectionCatalog,
      com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService credentials) {
    this.repository = repository;
    this.policy = policy;
    this.rules = rules;
    this.audit = audit;
    this.collectionCatalog = collectionCatalog;
    this.credentials = credentials;
  }

  @Transactional
  public UUID save(
      AccessScope scope, UUID id, String tenantName, String name, String url, String reference) {
    scope.requireEnvironment(id);
    policy.validate(url);
    if (reference == null
        || !reference.matches(
            "(env:[A-Z][A-Z0-9_]{0,100}|file:[a-zA-Z0-9_-]{1,100}|db:[0-9a-f-]{36})"))
      throw new IllegalArgumentException();
    if (reference.startsWith("db:"))
      credentials.require(
          scope.tenantId(), UUID.fromString(reference.substring(3)), "DYNATRACE", "API_TOKEN");
    repository.insertTenantIfAbsent(scope.tenantId(), tenantName);
    rules.initialize(scope.tenantId());
    repository.insert(id, scope.tenantId(), name, url, reference);
    audit.record(scope, "CREATE_ENVIRONMENT", id);
    return id;
  }

  public void bindCredential(AccessScope scope, UUID environment, UUID credential) {
    credentials.bindEnvironment(scope, environment, credential);
  }

  public List<Map<String, Object>> environments(AccessScope scope) {
    return repository.findAuthorized(scope);
  }

  public List<Map<String, Object>> providers() {
    return repository.findProviders().stream()
        .map(
            provider -> {
              Map<String, Object> result = new LinkedHashMap<>(provider);
              var capabilities = collectionCatalog.capabilities(provider.get("id").toString());
              result.put("collectionSupported", !capabilities.isEmpty());
              result.put("collectionCapabilities", capabilities);
              return result;
            })
        .toList();
  }
}
