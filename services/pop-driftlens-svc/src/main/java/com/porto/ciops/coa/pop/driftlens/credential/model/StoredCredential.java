package com.porto.ciops.coa.pop.driftlens.credential.model;

import java.time.Instant;
import java.util.UUID;

public record StoredCredential(
    UUID id,
    UUID tenantId,
    String provider,
    String kind,
    boolean enabled,
    Instant expiresAt,
    String keyId,
    byte[] nonce,
    byte[] ciphertext) {}
