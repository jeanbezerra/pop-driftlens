package com.porto.ciops.coa.pop.driftlens.identity.dto;

import java.util.List;
import java.util.UUID;

public record UserResponse(UUID id, UUID tenantId, String username, boolean enabled,
        List<String> roles, List<String> permissions, List<UUID> environments) {}
