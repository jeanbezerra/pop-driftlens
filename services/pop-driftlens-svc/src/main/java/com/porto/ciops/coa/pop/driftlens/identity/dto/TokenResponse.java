package com.porto.ciops.coa.pop.driftlens.identity.dto;

import java.util.UUID;

public record TokenResponse(String accessToken, String tokenType, long expiresIn, UUID tenantId) {
    @Override public String toString() { return "TokenResponse[redacted]"; }
}
