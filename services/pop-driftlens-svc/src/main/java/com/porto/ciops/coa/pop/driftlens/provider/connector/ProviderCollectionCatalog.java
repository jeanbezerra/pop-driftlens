package com.porto.ciops.coa.pop.driftlens.provider.connector;

import com.porto.ciops.coa.pop.driftlens.provider.model.*;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import java.util.*;

@Component
public class ProviderCollectionCatalog {
    private final List<ProviderConnector> connectors;

    public ProviderCollectionCatalog(List<ProviderConnector> connectors) {
        this.connectors = List.copyOf(connectors);
    }

    public List<CollectionCapability> capabilities(String provider) {
        var result = new java.util.ArrayList<>(connectors.stream().filter(c -> c.provider().equals(provider))
                .sorted(Comparator.comparing(c -> c.domain().name()))
                .map(c -> new CollectionCapability(c.domain(), c.configurationFields(),
                        List.of("FULL_SYNC", "RECONCILIATION"), 60, 86400)).toList());
        if (provider.equals("DYNATRACE")) result.add(new CollectionCapability(com.porto.ciops.coa.pop.driftlens.shared.model.DomainType.KUBERNETES, com.porto.ciops.coa.pop.driftlens.provider.dynatrace.model.DynatraceCollectionFields.kubernetes(), List.of("FULL_SYNC"), 60, 86400));
        return List.copyOf(result);
    }

    public void validate(String provider, DomainType domain, JsonNode config) {
        var capability = capabilities(provider).stream().filter(c -> c.domain() == domain)
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Collector not available for this provider and domain"));
        if (domain == DomainType.KUBERNETES) {
            com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesCollectionConfig.read(config);
            return;
        }
        for (var field : capability.configurationFields()) {
            var value = config.get(field.key());
            if (value == null || value.isNull()) {
                if (field.required()) throw new IllegalArgumentException("Required collection field: " + field.key());
                continue;
            }
            boolean valid = switch (field.type()) {
                case "boolean" -> value.isBoolean();
                case "text" -> value.isString() && !value.asText().isBlank() && value.asText().length() <= 512;
                case "string-list" -> value.isArray() && value.size() <= 50
                        && (!field.required() || !value.isEmpty());
                default -> false;
            };
            if (!valid) throw new IllegalArgumentException("Invalid collection field: " + field.key());
            if (field.type().equals("string-list")) {
                for (var item : value) if (!item.isString() || !item.asText().matches("[a-zA-Z0-9:._-]{1,200}"))
                    throw new IllegalArgumentException("Invalid schema identifier");
            }
        }
    }
}
