package com.porto.ciops.coa.pop.driftlens.temporalversioning.model;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.*;

public record CurrentEntityVersion(
        UUID id,
        UUID entity,
        int version,
        JsonNode payload,
        String hash,
        Instant from,
        boolean deleted,
        String normalizer,
        String schema) {}
