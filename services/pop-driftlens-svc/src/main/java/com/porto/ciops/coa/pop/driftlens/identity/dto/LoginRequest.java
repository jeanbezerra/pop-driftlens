package com.porto.ciops.coa.pop.driftlens.identity.dto;

import jakarta.validation.constraints.*;
import java.util.UUID;

public record LoginRequest(@NotNull UUID tenantId, @NotBlank @Size(max=100) String username,
        String password) {
    @Override public String toString() { return "LoginRequest[redacted]"; }
}
