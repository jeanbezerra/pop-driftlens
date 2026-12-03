package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client;

import com.porto.ciops.coa.pop.driftlens.provider.exception.ProviderException;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;

import tools.jackson.databind.JsonNode;

import java.util.*;
import java.util.function.*;

public final class ContractPages {

    private ContractPages() {}

    public static void collect(
            DynatraceClient client,
            CollectionContext context,
            String path,
            Map<String, String> initial,
            String arrayField,
            Function<JsonNode, ProviderObservation> mapping,
            Consumer<ProviderPage> sink) {
        Map<String, String> query = initial;
        var seen = new HashSet<String>();
        for (int number = 0; number < 10000; number++) {
            JsonNode raw = client.get(context, path, query);
            if (!raw.path(arrayField).isArray())
                throw new ProviderException("INVALID_PROVIDER_CONTRACT");
            var observations = new ArrayList<ProviderObservation>();
            raw.path(arrayField).forEach(n -> observations.add(mapping.apply(n)));
            sink.accept(new ProviderPage(path, raw, observations));
            String cursor = raw.path("nextPageKey").asText("");
            if (cursor.isBlank()) return;
            if (!seen.add(cursor)) throw new ProviderException("REPEATED_CURSOR");
            query = Map.of("nextPageKey", cursor);
        }
        throw new ProviderException("PAGE_LIMIT");
    }

    public static String requiredId(JsonNode node, String name) {
        String value = node.path(name).asText("");
        if (value.isBlank()) throw new ProviderException("MISSING_IDENTITY");
        return value;
    }
}
