package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

import java.util.List;

public record Health(
    String state,
    String coverage,
    String policyVersion,
    String message,
    long affectedWorkloads,
    long totalWorkloads,
    String observationState,
    List<String> reasons,
    List<Track> tracks) {}
