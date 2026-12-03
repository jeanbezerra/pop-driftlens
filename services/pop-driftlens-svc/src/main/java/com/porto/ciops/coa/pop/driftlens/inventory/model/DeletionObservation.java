package com.porto.ciops.coa.pop.driftlens.inventory.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record DeletionObservation(
        UUID collection, int missingCount, Instant missingSince, JsonNode config) {}
