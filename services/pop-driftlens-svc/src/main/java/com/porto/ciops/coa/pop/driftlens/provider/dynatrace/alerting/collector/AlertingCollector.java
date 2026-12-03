package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.alerting.collector;

import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.SettingsReader;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import org.springframework.stereotype.Component;

import java.util.function.Consumer;

@Component
public class AlertingCollector implements ProviderConnector {

    private final SettingsReader reader;

    public AlertingCollector(SettingsReader reader) {
        this.reader = reader;
    }

    public String provider() {
        return "DYNATRACE";
    }

    public DomainType domain() {
        return DomainType.ALERTING_POLICY;
    }

    public void collect(CollectionContext c, Consumer<ProviderPage> sink) {
        reader.collect(c, "builtin:alerting.profile", sink);
        reader.collect(c, "builtin:problem.notifications", sink);
    }
}
