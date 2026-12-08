package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

import java.time.Instant;
import java.util.List;

public record Track(
    String resource, String namespace, Instant from, long intervalMillis, List<String> states) {}
