package com.porto.ciops.coa.pop.driftlens.relationship.model;

import java.time.*;
import java.util.*;

public record RelationshipIdentity(
        UUID id,
        UUID tenant,
        UUID source,
        String target,
        String domain,
        String type,
        String origin) {}
