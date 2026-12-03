package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.mapper;

import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.ContractPages;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderLink;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.*;

public final class EntityMapper {

    private EntityMapper() {}

    public static ProviderObservation map(JsonNode node) {
        String id = ContractPages.requiredId(node, "entityId");
        var links = new ArrayList<ProviderLink>();
        for (JsonNode tag : node.path("tags"))
            links.add(new ProviderLink(tagId(tag), "TAG", "TAGGED_WITH", "entities", tag));
        for (JsonNode zone : node.path("managementZones"))
            links.add(
                    new ProviderLink(
                            ContractPages.requiredId(zone, "id"),
                            "MANAGEMENT_ZONE",
                            "IN_ZONE",
                            "entities",
                            zone));
        for (String direction : List.of("fromRelationships", "toRelationships")) {
            JsonNode relationships = node.path(direction);
            for (String type : relationships.propertyNames()) {
                for (JsonNode target : relationships.path(type)) {
                    String targetId = ContractPages.requiredId(target, "id");
                    String targetType = ContractPages.requiredId(target, "type");
                    links.add(
                            new ProviderLink(
                                    targetId,
                                    targetType,
                                    direction + ":" + type,
                                    "entities",
                                    Json.read("{}")));
                }
            }
        }
        ObjectNode payload = (ObjectNode) node.deepCopy();
        for (String field :
                List.of("tags", "managementZones", "fromRelationships", "toRelationships"))
            payload.remove(field);
        return new ProviderObservation(id, payload, "entities-v2", null, links);
    }

    public static String tagId(JsonNode tag) {
        return "tag:"
                + Json.hash(
                        Json.write(
                                new PayloadNormalizer().normalize(DomainType.TAG, tag, Set.of())));
    }
}
