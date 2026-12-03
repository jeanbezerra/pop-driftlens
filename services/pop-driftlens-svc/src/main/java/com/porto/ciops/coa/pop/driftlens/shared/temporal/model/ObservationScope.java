package com.porto.ciops.coa.pop.driftlens.shared.temporal.model;

import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import java.time.Instant;
import java.util.UUID;

public record ObservationScope(
        UUID tenant,
        String provider,
        UUID environment,
        UUID collection,
        UUID execution,
        DomainType domain,
        Instant at) {}
