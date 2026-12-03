package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client;

import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.model.OwnershipDirectoryData;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;

import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class OwnershipDirectoryClient {
    private final SettingsReader settings;

    public OwnershipDirectoryClient(SettingsReader settings) {
        this.settings = settings;
    }

    public OwnershipDirectoryData load(CollectionContext context) {
        if (!context.config().path("ownershipEnabled").asBoolean(false))
            return OwnershipDirectoryData.empty();
        Set<String> prefixes = new HashSet<>();
        Map<String, Set<String>> identifiers = new HashMap<>();
        settings.collect(
                context,
                "builtin:ownership.config",
                page ->
                        page.observations()
                                .forEach(
                                        o ->
                                                o.payload()
                                                        .path("value")
                                                        .path("ownershipIdentifiers")
                                                        .forEach(
                                                                key -> {
                                                                    if (key.path("enabled")
                                                                            .asBoolean(false))
                                                                        prefixes.add(
                                                                                ContractPages
                                                                                        .requiredId(
                                                                                                key,
                                                                                                "key"));
                                                                })));
        settings.collect(
                context,
                "builtin:ownership.teams",
                page ->
                        page.observations()
                                .forEach(
                                        o -> {
                                            String identifier =
                                                    ContractPages.requiredId(
                                                            o.payload().path("value"),
                                                            "identifier");
                                            add(identifiers, identifier, o.externalId());
                                            o.payload()
                                                    .path("value")
                                                    .path("supplementaryIdentifiers")
                                                    .forEach(
                                                            alias ->
                                                                    add(
                                                                            identifiers,
                                                                            ContractPages
                                                                                    .requiredId(
                                                                                            alias,
                                                                                            "supplementaryIdentifier"),
                                                                            o.externalId()));
                                        }));
        return new OwnershipDirectoryData(prefixes, identifiers);
    }

    private void add(Map<String, Set<String>> identifiers, String identifier, String id) {
        identifiers.computeIfAbsent(identifier, key -> new HashSet<>()).add(id);
    }
}
