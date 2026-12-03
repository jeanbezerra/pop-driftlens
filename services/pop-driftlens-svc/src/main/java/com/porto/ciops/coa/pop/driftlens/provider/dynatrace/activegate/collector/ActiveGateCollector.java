package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.activegate.collector;

import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.ContractPages;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.DynatraceClient;
import com.porto.ciops.coa.pop.driftlens.provider.exception.ProviderException;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Consumer;

@Component
public class ActiveGateCollector implements ProviderConnector {

    private final DynatraceClient client;

    public ActiveGateCollector(DynatraceClient client) {
        this.client = client;
    }

    public String provider() {
        return "DYNATRACE";
    }

    public DomainType domain() {
        return DomainType.ACTIVE_GATE_CONFIGURATION;
    }

    public void collect(CollectionContext c, Consumer<ProviderPage> sink) {
        var raw = client.get(c, "/api/v2/activeGates", Map.of());
        if (!raw.path("activeGates").isArray())
            throw new ProviderException("INVALID_ACTIVEGATES_CONTRACT");
        var observations = new ArrayList<ProviderObservation>();
        raw.path("activeGates")
                .forEach(
                        node ->
                                observations.add(
                                        new ProviderObservation(
                                                ContractPages.requiredId(node, "id"),
                                                node,
                                                "activegates-v2",
                                                null,
                                                List.of())));
        sink.accept(new ProviderPage("/api/v2/activeGates", raw, observations));
    }
}
