package com.porto.ciops.coa.pop.driftlens.normalization.model;

import tools.jackson.databind.node.*;

import java.util.*;

public record NormalizationPolicy(
        String version,
        Set<String> included,
        Set<String> excluded,
        Set<String> timestampPaths,
        Set<String> unorderedPaths) {

    public NormalizationPolicy {
        included = included == null ? Set.of() : Set.copyOf(included);
        excluded = excluded == null ? Set.of() : Set.copyOf(excluded);
        timestampPaths = timestampPaths == null ? Set.of() : Set.copyOf(timestampPaths);
        unorderedPaths = unorderedPaths == null ? Set.of() : Set.copyOf(unorderedPaths);
    }

    public NormalizationPolicy(String version, Set<String> included, Set<String> excluded) {
        this(version, included, excluded, Set.of(), Set.of());
    }
}
