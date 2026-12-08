package com.porto.ciops.coa.pop.driftlens.provider.connector;

import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import java.util.function.Consumer;
import java.util.List;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionField;

public interface ProviderConnector {

    String provider();

    DomainType domain();

    default List<CollectionField> configurationFields() { return List.of(); }

    void collect(CollectionContext context, Consumer<ProviderPage> pages);
}
