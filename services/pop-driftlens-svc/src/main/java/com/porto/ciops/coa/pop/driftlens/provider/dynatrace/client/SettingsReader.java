package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client;

import com.porto.ciops.coa.pop.driftlens.provider.exception.ProviderException;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;

/** Shared only by domains that actually use the Settings object contract. */
@Component
public class SettingsReader {

    private final DynatraceClient client;

    public SettingsReader(DynatraceClient client) {
        this.client = client;
    }

    public void collect(CollectionContext context, String schema, Consumer<ProviderPage> sink) {
        if (!schema.matches("[a-zA-Z0-9:._-]{1,200}"))
            throw new IllegalArgumentException("Invalid schema");
        JsonNode contract = client.get(context, "/api/v2/settings/schemas/" + schema, Map.of());
        if (!contract.path("schemaId").asText("").equals(schema)
                || !contract.path("properties").isObject())
            throw new ProviderException("INVALID_SETTINGS_SCHEMA");
        var sensitiveNames = new HashSet<String>();
        findSecrets(contract, sensitiveNames);
        ContractPages.collect(
                client,
                context,
                "/api/v2/settings/objects",
                Map.of(
                        "schemaIds",
                        schema,
                        "pageSize",
                        "500",
                        "fields",
                        "objectId,schemaId,schemaVersion,scope,value,modified"),
                "items",
                node -> {
                    String id = ContractPages.requiredId(node, "objectId");
                    if (!node.has("value") || !schema.equals(node.path("schemaId").asText()))
                        throw new ProviderException("INVALID_SETTINGS_OBJECT");
                    ObjectNode payload = (ObjectNode) node.deepCopy();
                    removeSecrets(payload, sensitiveNames);
                    return new ProviderObservation(
                            id,
                            payload,
                            ContractPages.requiredId(node, "schemaVersion"),
                            node.path("modified").isNumber()
                                    ? Instant.ofEpochMilli(node.path("modified").asLong())
                                    : null,
                            List.of());
                },
                page -> {
                    JsonNode safe = page.raw().deepCopy();
                    removeSecrets(safe, sensitiveNames);
                    sink.accept(new ProviderPage(page.operation(), safe, page.observations()));
                });
    }

    private void findSecrets(JsonNode node, Set<String> names) {
        if (node.isObject())
            for (String name : node.propertyNames()) {
                JsonNode child = node.path(name);
                if (child.isObject() && "secret".equalsIgnoreCase(child.path("type").asText("")))
                    names.add(name);
                findSecrets(child, names);
            }
        else if (node.isArray()) node.forEach(child -> findSecrets(child, names));
    }

    private void removeSecrets(JsonNode node, Set<String> names) {
        if (node instanceof ObjectNode object) {
            names.forEach(object::remove);
            new ArrayList<>(object.propertyNames())
                    .forEach(name -> removeSecrets(object.path(name), names));
        } else if (node.isArray()) node.forEach(child -> removeSecrets(child, names));
    }
}
