package com.porto.ciops.coa.pop.driftlens.inventory.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record CurrentDeletionState(JsonNode payload, String schemaVersion) {}
