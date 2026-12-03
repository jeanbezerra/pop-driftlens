package com.porto.ciops.coa.pop.driftlens.relationship.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record CurrentRelationship(
        UUID id, RelationshipKey key, UUID version, JsonNode metadata, Instant validFrom) {}
