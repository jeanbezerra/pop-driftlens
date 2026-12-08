package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

import java.time.Instant;

public record Event(
    String id,
    String objectUid,
    String kind,
    String resource,
    String namespace,
    String workloadKind,
    String workload,
    String reason,
    String message,
    String type,
    Instant firstSeen,
    Instant lastSeen,
    long occurrences,
    boolean countKnown,
    String timeBasis,
    String origin) {}
