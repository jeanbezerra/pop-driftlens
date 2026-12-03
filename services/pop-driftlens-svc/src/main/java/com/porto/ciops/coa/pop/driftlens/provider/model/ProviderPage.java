package com.porto.ciops.coa.pop.driftlens.provider.model;

import tools.jackson.databind.JsonNode;

import java.util.List;

public record ProviderPage(
        String operation, JsonNode raw, List<ProviderObservation> observations) {}
