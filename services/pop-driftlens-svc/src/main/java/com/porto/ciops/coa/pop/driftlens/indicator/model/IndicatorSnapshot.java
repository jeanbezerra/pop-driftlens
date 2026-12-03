package com.porto.ciops.coa.pop.driftlens.indicator.model;

import java.time.*;
import java.util.*;

public record IndicatorSnapshot(
        UUID tenant,
        UUID environment,
        String domain,
        String indicator,
        Instant at,
        long numerator,
        long denominator,
        Double value,
        String quality,
        Map<String, ?> dimensions) {}
