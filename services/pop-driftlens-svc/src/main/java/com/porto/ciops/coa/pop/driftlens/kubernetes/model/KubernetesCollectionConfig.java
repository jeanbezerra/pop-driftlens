package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

import java.time.Instant;
import java.util.*;
import tools.jackson.databind.JsonNode;

/** Recurring collector settings; absolute dates belong only to an execution snapshot. */
public record KubernetesCollectionConfig(
    String clusterUid, List<String> namespaces, int lookbackSeconds, boolean events, boolean stability) {
  public static KubernetesCollectionConfig read(JsonNode config) {
    if (config == null || !config.isObject()) throw new IllegalArgumentException("Invalid Kubernetes settings");
    Set<String> allowed = Set.of("clusterUid", "namespaces", "lookbackSeconds", "events", "stability");
    for (String key : config.propertyNames())
      if (!allowed.contains(key)) throw new IllegalArgumentException("Unsupported Kubernetes setting: " + key);
    var cluster = config.path("clusterUid");
    if (!cluster.isString() || !cluster.asText().matches("[a-zA-Z0-9._:-]{1,200}"))
      throw new IllegalArgumentException("Choose a Kubernetes cluster");
    var window = config.path("lookbackSeconds");
    if (!window.isMissingNode() && (!window.isIntegralNumber() || !window.canConvertToInt()))
      throw new IllegalArgumentException("Invalid Kubernetes lookbackSeconds");
    int seconds = window.asInt(1800);
    if (seconds < 300 || seconds > 86400)
      throw new IllegalArgumentException("Kubernetes window must be between five minutes and 24 hours");
    var selected = new TreeSet<String>();
    var namespaces = config.path("namespaces");
    if (!namespaces.isMissingNode()) {
      if (!namespaces.isArray() || namespaces.size() > 20)
        throw new IllegalArgumentException("Choose up to 20 namespaces");
      for (var name : namespaces) {
        if (!name.isString() || !name.asText().matches("[a-z0-9][a-z0-9-]{0,62}"))
          throw new IllegalArgumentException("Invalid Kubernetes namespace");
        selected.add(name.asText());
      }
    }
    return new KubernetesCollectionConfig(cluster.asText(), List.copyOf(selected), seconds,
        flag(config, "events"), flag(config, "stability"));
  }

  private static boolean flag(JsonNode config, String key) {
    var value = config.path(key);
    if (!value.isMissingNode() && !value.isBoolean())
      throw new IllegalArgumentException("Invalid Kubernetes setting: " + key);
    return value.asBoolean(true);
  }

  public KubernetesScope scope(UUID environment, Instant to) {
    return new KubernetesScope(environment, clusterUid, namespaces, to.minusSeconds(lookbackSeconds), to, events, stability);
  }
}
