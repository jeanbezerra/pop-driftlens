package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.mapper;

import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.model.OwnershipDirectoryData;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderLink;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;

import java.util.*;

public final class OwnershipMapper {
    private OwnershipMapper() {}

    public static ProviderObservation enrich(
            ProviderObservation source, OwnershipDirectoryData directory) {
        var links = new ArrayList<>(source.links());
        for (var tag : source.links())
            if (tag.targetDomain().equals("TAG")
                    && directory.prefixes().stream()
                            .anyMatch(
                                    prefix ->
                                            tag.metadata()
                                                    .path("key")
                                                    .asText("")
                                                    .startsWith(prefix))) {
                String identifier = tag.metadata().path("value").asText("");
                if (identifier.isBlank()) continue;
                Set<String> teams = directory.identifiers().get(identifier);
                if (teams == null)
                    links.add(
                            new ProviderLink(
                                    identifier,
                                    "OWNERSHIP_UNKNOWN",
                                    "UNRESOLVED_OWNER",
                                    "ownership-tags",
                                    tag.metadata()));
                else
                    teams.forEach(
                            team ->
                                    links.add(
                                            new ProviderLink(
                                                    team,
                                                    "OWNERSHIP",
                                                    "OWNED_BY",
                                                    "ownership-tags",
                                                    tag.metadata())));
            }
        return new ProviderObservation(
                source.externalId(),
                source.payload(),
                source.schemaVersion(),
                source.sourceModifiedAt(),
                links);
    }
}
