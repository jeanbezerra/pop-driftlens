package com.porto.ciops.coa.pop.driftlens.provider.model;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

public record CollectionContext(
        UUID tenantId,
        UUID environmentId,
        UUID executionId,
        String baseUrl,
        String secretRef,
        JsonNode config) {}
