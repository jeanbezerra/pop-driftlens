package com.porto.ciops.coa.pop.driftlens.collection.model;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

public record CollectionSubmission(
        UUID id, UUID tenant, UUID collection, String mode, UUID parent, JsonNode config) {}
