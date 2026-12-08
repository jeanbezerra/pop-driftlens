package com.porto.ciops.coa.pop.driftlens.provider.model;

import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import java.util.List;

public record CollectionCapability(DomainType domain, List<CollectionField> configurationFields,
        List<String> syncModes, int minIntervalSeconds, int maxIntervalSeconds) {}
