package com.porto.ciops.coa.pop.driftlens.assessment.model;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

public record AssessmentRuleSeed(UUID id, UUID tenant, String name, JsonNode definition) {}
