package com.porto.ciops.coa.pop.driftlens.relationship.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record RelationshipVersion(
        UUID id, UUID relationship, Instant validFrom, Instant observedAt, JsonNode metadata) {}
