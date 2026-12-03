package com.porto.ciops.coa.pop.driftlens.temporalversioning.model;

import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;

import java.time.*;
import java.util.*;

public record EntityIdentity(
        UUID id,
        UUID tenant,
        String provider,
        UUID environment,
        DomainType domain,
        String externalId) {}
