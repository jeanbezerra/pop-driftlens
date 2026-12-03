package com.porto.ciops.coa.pop.driftlens.inventory.model;

import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import java.time.Instant;
import java.util.*;

public record InventoryFilter(
        UUID environment,
        String provider,
        DomainType domain,
        String externalId,
        Instant from,
        Instant to,
        String operation,
        String criticality,
        String ownership,
        String tag) {}
