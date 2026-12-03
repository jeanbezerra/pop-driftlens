package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.ownership.collector;

import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.SettingsReader;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import org.springframework.stereotype.Component;

import java.util.function.Consumer;

@Component
public class OwnershipCollector implements ProviderConnector {

    private final SettingsReader reader;

    public OwnershipCollector(SettingsReader reader) {
        this.reader = reader;
    }

    public String provider() {
        return "DYNATRACE";
    }

    public DomainType domain() {
        return DomainType.OWNERSHIP;
    }

    public void collect(CollectionContext c, Consumer<ProviderPage> sink) {
        reader.collect(c, "builtin:ownership.teams", sink);
        reader.collect(c, "builtin:ownership.config", sink);
    }
}
