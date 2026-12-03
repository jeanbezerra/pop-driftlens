package com.porto.ciops.coa.pop.driftlens.provider.model;

import tools.jackson.databind.JsonNode;

public record ProviderLink(
        String targetId, String targetDomain, String type, String origin, JsonNode metadata) {}
