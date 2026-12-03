package com.porto.ciops.coa.pop.driftlens.provider.connector;

import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import java.util.function.Consumer;

public interface ProviderConnector {

    String provider();

    DomainType domain();

    void collect(CollectionContext context, Consumer<ProviderPage> pages);
}
