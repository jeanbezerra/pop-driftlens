package com.porto.ciops.coa.pop.driftlens.assessment.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record AssessmentRuleVersion(UUID id, JsonNode definition) {}
