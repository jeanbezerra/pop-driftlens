package com.porto.ciops.coa.pop.driftlens.identity.model;

import java.time.Instant;
import java.util.UUID;

public record IdentityUser(UUID id, UUID tenantId, String username, String passwordHash,
        boolean enabled, long tokenVersion, int failedAttempts, Instant lockedUntil) {
    @Override
    public String toString() {
        return "IdentityUser[id=" + id + ", tenantId=" + tenantId + ", username=" + username + "]";
    }
}
