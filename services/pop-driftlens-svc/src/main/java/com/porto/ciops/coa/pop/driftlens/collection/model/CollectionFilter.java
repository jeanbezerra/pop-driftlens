package com.porto.ciops.coa.pop.driftlens.collection.model;

import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import java.util.UUID;

public record CollectionFilter(UUID environment, String provider, DomainType domain,
        Boolean enabled, String search, String lastStatus) {
    public static CollectionFilter empty() { return new CollectionFilter(null, null, null, null, null, null); }
}
