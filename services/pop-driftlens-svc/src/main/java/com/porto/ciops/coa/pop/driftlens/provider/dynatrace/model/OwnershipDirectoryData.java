package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.model;

import java.util.*;
import java.util.stream.Collectors;

public record OwnershipDirectoryData(Set<String> prefixes, Map<String, Set<String>> identifiers) {
    public OwnershipDirectoryData {
        prefixes = Set.copyOf(prefixes);
        identifiers =
                identifiers.entrySet().stream()
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        Map.Entry::getKey, e -> Set.copyOf(e.getValue())));
    }

    public static OwnershipDirectoryData empty() {
        return new OwnershipDirectoryData(Set.of(), Map.of());
    }
}
