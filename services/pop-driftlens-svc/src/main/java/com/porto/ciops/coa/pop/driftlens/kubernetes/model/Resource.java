package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

import java.time.Instant;
import java.util.List;

public record Resource(
    String id,
    String uid,
    String kind,
    String name,
    String namespace,
    String parentUid,
    String workloadKind,
    String workload,
    String node,
    String phase,
    Integer desired,
    Integer ready,
    String state,
    List<String> reasons,
    Instant observedAt) {}
