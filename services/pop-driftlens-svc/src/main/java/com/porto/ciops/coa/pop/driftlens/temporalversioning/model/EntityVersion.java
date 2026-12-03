package com.porto.ciops.coa.pop.driftlens.temporalversioning.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record EntityVersion(
        UUID id,
        UUID tenant,
        UUID entity,
        int version,
        JsonNode payload,
        String hash,
        Instant validFrom,
        Instant collectedAt,
        Instant sourceModifiedAt,
        UUID execution,
        String normalizerVersion,
        String schemaVersion,
        boolean deleted,
        UUID previousVersion) {}
