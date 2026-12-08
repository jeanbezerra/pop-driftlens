package com.porto.ciops.coa.pop.driftlens.credential.service;

import com.porto.ciops.coa.pop.driftlens.credential.crypto.CredentialCipher;
import com.porto.ciops.coa.pop.driftlens.credential.dto.CredentialRequest;
import com.porto.ciops.coa.pop.driftlens.credential.model.*;
import com.porto.ciops.coa.pop.driftlens.credential.repository.CredentialRepository;
import com.porto.ciops.coa.pop.driftlens.provider.authentication.ExternalSecretResolver;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.CursorPage;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CredentialService {
  private static final Map<String, Set<String>> KINDS =
      Map.of(
          "DYNATRACE",
          Set.of("API_TOKEN", "PLATFORM_TOKEN"),
          "DATADOG",
          Set.of("API_KEY", "APPLICATION_KEY"),
          "NEW_RELIC",
          Set.of("USER_API_KEY"));
  private final CredentialRepository repository;
  private final CredentialCipher cipher;
  private final ExternalSecretResolver legacy;
  private final AdministrativeAuditService audit;

  public CredentialService(
      CredentialRepository repository,
      CredentialCipher cipher,
      ExternalSecretResolver legacy,
      AdministrativeAuditService audit) {
    this.repository = repository;
    this.cipher = cipher;
    this.legacy = legacy;
    this.audit = audit;
  }

  private static String aad(UUID tenant, UUID id, String provider, String kind) {
    return "driftlens-credential-v1|" + tenant + "|" + id + "|" + provider + "|" + kind;
  }

  public CursorPage list(
      AccessScope scope, String provider, String kind, String search, UUID cursor, int limit) {
    if (limit < 1
        || limit > 100
        || provider.length() > 40
        || kind.length() > 40
        || search.length() > 100) throw new IllegalArgumentException();
    return CursorPage.fromRows(
        repository.list(scope.tenantId(), provider, kind, search.strip(), cursor, limit + 1),
        limit);
  }

  @Transactional
  public UUID save(AccessScope scope, UUID id, CredentialRequest request) {
    validateMetadata(request);
    StoredCredential previous = id == null ? null : repository.find(scope.tenantId(), id);
    if (previous != null
        && (!previous.provider().equals(request.provider())
            || !previous.kind().equals(request.kind())))
      throw new IllegalArgumentException("Credential provider and kind are immutable");
    UUID target = id == null ? UUID.randomUUID() : id;
    EncryptedSecret encrypted;
    if (request.secret() == null || request.secret().isBlank()) {
      if (previous == null) throw new IllegalArgumentException("A token is required");
      encrypted = new EncryptedSecret(previous.keyId(), previous.nonce(), previous.ciphertext());
    } else {
      String secret = request.secret().strip();
      validateSecret(request.kind(), secret);
      encrypted =
          cipher.encrypt(secret, aad(scope.tenantId(), target, request.provider(), request.kind()));
    }
    repository.save(
        target,
        scope.tenantId(),
        request.provider(),
        request.kind(),
        request.name().strip(),
        request.enabled(),
        request.expiresAt(),
        encrypted);
    audit.record(scope, "SAVE_PROVIDER_CREDENTIAL", target);
    return target;
  }

  private static void validateMetadata(CredentialRequest r) {
    if (r.provider() == null
        || r.kind() == null
        || r.name() == null
        || r.name().isBlank()
        || r.name().length() > 100
        || !KINDS.getOrDefault(r.provider(), Set.of()).contains(r.kind()))
      throw new IllegalArgumentException("Invalid credential metadata");
  }

  private static void validateSecret(String kind, String secret) {
    if (secret.length() < 10
        || secret.length() > 16384
        || secret.chars().anyMatch(c -> c < 33 || c > 126))
      throw new IllegalArgumentException("Invalid token value");
    if (kind.equals("PLATFORM_TOKEN") && secret.startsWith("dt0c01."))
      throw new IllegalArgumentException("A classic token cannot authenticate to the Platform API");
    if (kind.equals("API_TOKEN") && secret.startsWith("dt0s16."))
      throw new IllegalArgumentException("Choose the Platform token kind");
  }

  private static void usable(StoredCredential row, String provider, String kind) {
    if (!row.provider().equals(provider)
        || !row.kind().equals(kind)
        || !row.enabled()
        || row.expiresAt() != null && !row.expiresAt().isAfter(Instant.now()))
      throw new IllegalArgumentException(
          "Credential is unavailable or has a different provider/kind");
  }

  public void require(UUID tenant, UUID id, String provider, String kind) {
    if (id == null) throw new IllegalArgumentException();
    usable(repository.find(tenant, id), provider, kind);
  }

  public String useSecret(UUID tenant, UUID id, String provider, String kind) {
    if (tenant == null) throw new IllegalStateException("SECRET_UNAVAILABLE");
    var row = repository.find(tenant, id);
    usable(row, provider, kind);
    return cipher.decrypt(
        new EncryptedSecret(row.keyId(), row.nonce(), row.ciphertext()),
        aad(tenant, id, row.provider(), row.kind()));
  }

  @Transactional
  public void importLegacy(
      UUID tenant,
      UUID environment,
      String provider,
      String kind,
      String reference,
      boolean platform) {
    UUID id =
        UUID.nameUUIDFromBytes(
            (tenant + "|" + provider + "|" + kind + "|" + reference)
                .getBytes(StandardCharsets.UTF_8));
    try {
      repository.find(tenant, id);
    } catch (org.springframework.dao.EmptyResultDataAccessException absent) {
      String value = legacy.resolve(reference);
      validateSecret(kind, value);
      repository.save(
          id,
          tenant,
          provider,
          kind,
          "Migrada · " + kind + " · " + id.toString().substring(0, 8),
          true,
          null,
          cipher.encrypt(value, aad(tenant, id, provider, kind)));
    }
    repository.bind(tenant, environment, id, platform);
  }

  @Transactional
  public void bindEnvironment(AccessScope scope, UUID environment, UUID credential) {
    scope.requireEnvironment(environment);
    if (!repository.environmentProvider(scope.tenantId(), environment).equals("DYNATRACE"))
      throw new IllegalArgumentException("Provider not supported");
    require(scope.tenantId(), credential, "DYNATRACE", "API_TOKEN");
    repository.bind(scope.tenantId(), environment, credential, false);
    audit.record(scope, "BIND_ENVIRONMENT_CREDENTIAL", environment);
  }
}
