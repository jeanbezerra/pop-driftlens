package com.porto.ciops.coa.pop.driftlens.collection.dto;

import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import jakarta.validation.constraints.*;

import org.springframework.web.bind.annotation.*;

import tools.jackson.databind.JsonNode;

import java.util.*;

public record CollectionDefinitionRequest(
        @NotNull UUID environmentId,
        @NotNull DomainType domain,
        @NotNull JsonNode config,
        @Min(60) @Max(86400) int intervalSeconds,
        boolean enabled) {}
