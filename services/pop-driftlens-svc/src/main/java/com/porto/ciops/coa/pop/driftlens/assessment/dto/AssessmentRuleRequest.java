package com.porto.ciops.coa.pop.driftlens.assessment.dto;

import jakarta.validation.constraints.*;

import org.springframework.web.bind.annotation.*;

import tools.jackson.databind.JsonNode;

import java.util.*;

public record AssessmentRuleRequest(
        @NotBlank @Size(max = 200) String name, @NotNull JsonNode definition) {}
