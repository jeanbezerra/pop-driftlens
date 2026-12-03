package com.porto.ciops.coa.pop.driftlens.assessment.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record AssessmentChange(
        String operation,
        boolean technical,
        String domain,
        UUID environment,
        JsonNode before,
        JsonNode after) {}
