package com.porto.ciops.coa.pop.driftlens.provider.model;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;

public record ProviderObservation(
        String externalId,
        JsonNode payload,
        String schemaVersion,
        Instant sourceModifiedAt,
        List<ProviderLink> links) {}
