package com.porto.ciops.coa.pop.driftlens.identity.dto;

import jakarta.validation.constraints.*;

public record SetupRequest(String setupToken,
        @NotBlank @Size(max=100) String tenantName,
        @NotBlank @Size(max=100) String username,
        String password) {
    @Override public String toString() { return "SetupRequest[redacted]"; }
}
