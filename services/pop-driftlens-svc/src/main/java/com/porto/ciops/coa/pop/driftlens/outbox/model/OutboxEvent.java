package com.porto.ciops.coa.pop.driftlens.outbox.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record OutboxEvent(UUID id, UUID tenant, String type, UUID aggregate, JsonNode payload) {}
