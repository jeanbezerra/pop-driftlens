package com.porto.ciops.coa.pop.driftlens.collection.model;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesCollectionConfig;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public final class CollectionConfiguration {
  private CollectionConfiguration() {}

  /** Freeze a relative window when queued, identically for manual and Quartz submissions. */
  public static JsonNode snapshot(String domain, UUID environment, JsonNode config, Instant at) {
    if (!"KUBERNETES".equals(domain)) return config;
    return Json.read(Json.write(KubernetesCollectionConfig.read(config).scope(environment, at)));
  }
}
