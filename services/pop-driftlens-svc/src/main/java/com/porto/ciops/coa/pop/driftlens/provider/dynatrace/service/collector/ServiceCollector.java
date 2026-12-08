package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.service.collector;

import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.ContractPages;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.DynatraceClient;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.OwnershipDirectoryClient;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.mapper.EntityMapper;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.mapper.OwnershipMapper;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.function.Consumer;

@Component
public class ServiceCollector implements ProviderConnector {

    private final DynatraceClient client;
    private final OwnershipDirectoryClient directory;

    public ServiceCollector(DynatraceClient client, OwnershipDirectoryClient directory) {
        this.client = client;
        this.directory = directory;
    }

    public String provider() {
        return "DYNATRACE";
    }

    public DomainType domain() {
        return DomainType.SERVICE;
    }

    @Override
    public java.util.List<com.porto.ciops.coa.pop.driftlens.provider.model.CollectionField> configurationFields() {
        return com.porto.ciops.coa.pop.driftlens.provider.dynatrace.model.DynatraceCollectionFields.entities(true);
    }

    public void collect(CollectionContext c, Consumer<ProviderPage> sink) {
        var ownership = directory.load(c);
        ContractPages.collect(
                client,
                c,
                "/api/v2/entities",
                Map.of(
                        "entitySelector",
                        "type(SERVICE)",
                        "from",
                        c.config().path("from").asText("now-2h"),
                        "pageSize",
                        "500",
                        "fields",
                        "+properties,+tags,+managementZones,+fromRelationships,+toRelationships"),
                "entities",
                node -> OwnershipMapper.enrich(EntityMapper.map(node), ownership),
                sink);
    }
}
