package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

import java.time.Instant;
import java.util.List;

public record KubernetesEvidence(
    List<Resource> resources,
    List<Event> events,
    List<Metric> metrics,
    List<Coverage> coverage,
    Instant observedAt) {}
