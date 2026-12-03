package com.porto.ciops.coa.pop.driftlens.temporalversioning.model;

import java.time.*;
import java.util.*;

public record EntityObservationUpdate(
        UUID entity, Instant observedAt, UUID execution, UUID collection, String state) {}
