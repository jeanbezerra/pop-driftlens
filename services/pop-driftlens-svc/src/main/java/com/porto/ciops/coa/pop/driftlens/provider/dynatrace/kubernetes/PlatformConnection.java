package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import java.util.UUID;

public record PlatformConnection(UUID tenantId, String url, String secretRef) {
  public PlatformConnection(String url, String secretRef) {
    this(null, url, secretRef);
  }
}
