package com.porto.ciops.coa.pop.driftlens.collection.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record ReplaySource(Instant observedAt, JsonNode config, long stagedCount) {}
