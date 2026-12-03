package com.porto.ciops.coa.pop.driftlens.shared.security.model;

import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.UUID;

public record AccessScope(UUID tenantId, List<UUID> environments, String subject) {

    public void requireEnvironment(UUID id) {
        if (!environments.contains(id))
            throw new AccessDeniedException("CreateEnvironmentRequest not authorized");
    }
}
