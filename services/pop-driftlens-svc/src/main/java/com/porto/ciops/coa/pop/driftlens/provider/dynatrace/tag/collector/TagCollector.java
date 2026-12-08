package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.tag.collector;

import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.ContractPages;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.DynatraceClient;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.SettingsReader;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.mapper.EntityMapper;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Consumer;

@Component
public class TagCollector implements ProviderConnector {

    private final SettingsReader reader;

    private final DynatraceClient client;

    public TagCollector(SettingsReader reader, DynatraceClient client) {
        this.reader = reader;
        this.client = client;
    }

    public String provider() {
        return "DYNATRACE";
    }

    public DomainType domain() {
        return DomainType.TAG;
    }

    @Override
    public java.util.List<com.porto.ciops.coa.pop.driftlens.provider.model.CollectionField> configurationFields() {
        return com.porto.ciops.coa.pop.driftlens.provider.dynatrace.model.DynatraceCollectionFields.entities(false);
    }

    public void collect(CollectionContext c, Consumer<ProviderPage> sink) {
        reader.collect(c, "builtin:tags.auto-tagging", sink);
        for (String type : List.of("HOST", "SERVICE")) {
            ContractPages.collect(
                    client,
                    c,
                    "/api/v2/entities",
                    Map.of(
                            "entitySelector",
                            "type(" + type + ")",
                            "from",
                            c.config().path("from").asText("now-2h"),
                            "pageSize",
                            "500",
                            "fields",
                            "+tags"),
                    "entities",
                    EntityMapper::map,
                    page -> {
                        var tags = new LinkedHashMap<String, ProviderObservation>();
                        page.raw()
                                .path("entities")
                                .forEach(
                                        entity ->
                                                entity.path("tags")
                                                        .forEach(
                                                                tag -> {
                                                                    String id =
                                                                            EntityMapper.tagId(tag);
                                                                    tags.put(
                                                                            id,
                                                                            new ProviderObservation(
                                                                                    id,
                                                                                    Json.MAPPER
                                                                                            .createObjectNode()
                                                                                            .put(
                                                                                                    "kind",
                                                                                                    "EFFECTIVE_TAG")
                                                                                            .put(
                                                                                                    "origin",
                                                                                                    "UNKNOWN")
                                                                                            .set(
                                                                                                    "tag",
                                                                                                    tag),
                                                                                    "tags-v2",
                                                                                    null,
                                                                                    List.of()));
                                                                }));
                        sink.accept(
                                new ProviderPage(
                                        page.operation(), page.raw(), List.copyOf(tags.values())));
                    });
        }
    }
}
