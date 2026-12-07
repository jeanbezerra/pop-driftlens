package com.porto.ciops.coa.pop.driftlens.identity.model;

import java.util.List;
import java.util.UUID;

public record IdentityAccess(IdentityUser user, List<String> roles, List<String> permissions,
        List<UUID> environments) {}
