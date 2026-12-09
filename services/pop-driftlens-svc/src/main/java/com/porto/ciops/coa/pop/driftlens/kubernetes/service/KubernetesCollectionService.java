package com.porto.ciops.coa.pop.driftlens.kubernetes.service;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesCollectionConfig;
import com.porto.ciops.coa.pop.driftlens.kubernetes.repository.KubernetesRepository;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/** Local validation for the standard collection workflow. Never queries the provider. */
@Service
public class KubernetesCollectionService {
  private final KubernetesRepository repository;

  public KubernetesCollectionService(KubernetesRepository repository) {
    this.repository = repository;
  }

  public void validate(AccessScope access, UUID environment, JsonNode config) {
    access.requireEnvironment(environment);
    var settings = KubernetesCollectionConfig.read(config);
    repository.requireDynatrace(access.tenantId(), environment);
    if (repository.connection(access.tenantId(), environment).isEmpty()) {
      if (!Boolean.TRUE.equals(
          repository.environmentMetadata(access.tenantId(), environment).get("credentialUsable")))
        throw new IllegalArgumentException("A credencial deste ambiente está indisponível");
      return;
    }
    if (!Boolean.TRUE.equals(
        repository.connectionMetadata(access.tenantId(), environment).get("credentialUsable")))
      throw new IllegalArgumentException(
          "The saved Kubernetes configuration has an unavailable credential");
    for (var cluster : repository.catalog(access.tenantId(), environment).path("clusters"))
      if (settings.clusterUid().equals(cluster.path("uid").asText())) return;
    throw new IllegalArgumentException("Verify access and choose a discovered cluster");
  }
}
