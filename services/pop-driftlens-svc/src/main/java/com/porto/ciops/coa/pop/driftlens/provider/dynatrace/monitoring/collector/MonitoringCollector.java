package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.monitoring.collector;

import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.SettingsReader;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import org.springframework.stereotype.Component;

import java.util.function.Consumer;

@Component
public class MonitoringCollector implements ProviderConnector {

    private final SettingsReader reader;

    public MonitoringCollector(SettingsReader reader) {
        this.reader = reader;
    }

    public String provider() {
        return "DYNATRACE";
    }

    public DomainType domain() {
        return DomainType.MONITORING_CONFIGURATION;
    }

    @Override
    public java.util.List<com.porto.ciops.coa.pop.driftlens.provider.model.CollectionField> configurationFields() {
        return com.porto.ciops.coa.pop.driftlens.provider.dynatrace.model.DynatraceCollectionFields.monitoring();
    }

    public void collect(CollectionContext c, Consumer<ProviderPage> sink) {
        var schemas = c.config().path("schemas");
        if (!schemas.isArray() || schemas.isEmpty())
            throw new IllegalArgumentException("Monitoring schemas must be explicitly configured");
        schemas.forEach(schema -> reader.collect(c, schema.asText(), sink));
    }
}
