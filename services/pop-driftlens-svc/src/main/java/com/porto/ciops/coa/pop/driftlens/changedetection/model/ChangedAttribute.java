package com.porto.ciops.coa.pop.driftlens.changedetection.model;

import tools.jackson.databind.JsonNode;

import java.time.*;
import java.util.*;

public record ChangedAttribute(
        UUID change,
        int ordinal,
        String path,
        String operation,
        JsonNode previousValue,
        JsonNode currentValue,
        String category) {}
