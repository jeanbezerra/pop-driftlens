package com.porto.ciops.coa.pop.driftlens.provider.authentication;

import com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService;
import java.util.UUID;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

@Component
@Primary
public class StoredSecretResolver implements SecretResolver {
  private final CredentialService credentials;
  private final ExternalSecretResolver legacy;

  public StoredSecretResolver(CredentialService credentials, ExternalSecretResolver legacy) {
    this.credentials = credentials;
    this.legacy = legacy;
  }

  public String resolve(String reference) {
    if (reference != null && reference.startsWith("db:"))
      throw new IllegalStateException("SECRET_UNAVAILABLE");
    return legacy.resolve(reference);
  }

  @Override
  public String resolve(UUID tenant, String reference, String provider, String kind) {
    if (reference == null) throw new IllegalStateException("SECRET_UNAVAILABLE");
    if (!reference.startsWith("db:")) return legacy.resolve(reference);
    try {
      return credentials.useSecret(tenant, UUID.fromString(reference.substring(3)), provider, kind);
    } catch (RuntimeException failure) {
      throw new IllegalStateException("SECRET_UNAVAILABLE");
    }
  }
}
