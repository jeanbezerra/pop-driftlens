package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

import java.time.*;
import java.util.*;

public record KubernetesScope(
    UUID environmentId,
    String clusterUid,
    List<String> namespaces,
    Instant from,
    Instant to,
    boolean events,
    boolean stability) {
  public KubernetesScope {
    if (environmentId == null
        || clusterUid == null
        || !clusterUid.matches("[a-zA-Z0-9._:-]{1,200}"))
      throw new IllegalArgumentException("Choose an environment and cluster");
    namespaces = namespaces == null ? List.of() : namespaces.stream().distinct().sorted().toList();
    if (namespaces.size() > 20
        || namespaces.stream().anyMatch(n -> !n.matches("[a-z0-9][a-z0-9-]{0,62}")))
      throw new IllegalArgumentException("Invalid namespaces");
    if (from == null
        || to == null
        || !from.isBefore(to)
        || Duration.between(from, to).compareTo(Duration.ofHours(24)) > 0
        || Duration.between(from, to).compareTo(Duration.ofMinutes(5)) < 0
        || to.isAfter(Instant.now().plusSeconds(60)))
      throw new IllegalArgumentException("Choose a window between five minutes and 24 hours");
  }

  public int intervalSeconds() {
    long seconds = Duration.between(from, to).toSeconds();
    return (int) Math.max(60, Math.ceil(seconds / 360.0 / 60) * 60);
  }
}
