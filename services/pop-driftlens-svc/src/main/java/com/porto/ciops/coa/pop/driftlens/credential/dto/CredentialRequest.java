package com.porto.ciops.coa.pop.driftlens.credential.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

public record CredentialRequest(
    String name,
    String provider,
    String kind,
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String secret,
    boolean enabled,
    Instant expiresAt) {
  @Override
  public String toString() {
    return "CredentialRequest[REDACTED]";
  }
}
