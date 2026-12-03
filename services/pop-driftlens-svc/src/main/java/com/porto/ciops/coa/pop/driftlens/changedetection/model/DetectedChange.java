package com.porto.ciops.coa.pop.driftlens.changedetection.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record DetectedChange(
        UUID id,
        UUID tenant,
        UUID entity,
        UUID previousVersion,
        UUID currentVersion,
        String operation,
        Instant detectedAt,
        JsonNode patch,
        boolean technical,
        String subjectType,
        JsonNode beforeContext,
        JsonNode afterContext) {}
