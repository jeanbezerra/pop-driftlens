package com.porto.ciops.coa.pop.driftlens.collection.model;

import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record CollectionExecutionContext(
        UUID tenant,
        UUID collection,
        String mode,
        Instant observedAt,
        JsonNode config,
        UUID parent,
        DomainType domain,
        UUID environment,
        String provider,
        String baseUrl,
        String secretRef,
        boolean enabled) {}
