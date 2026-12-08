package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

import java.time.Instant;
import java.util.List;

public record Metric(
    String key,
    String label,
    String unit,
    String namespace,
    String workload,
    String kind,
    String node,
    String condition,
    String conditionStatus,
    String phase,
    Instant from,
    long intervalMillis,
    List<Double> values) {}
