package com.porto.ciops.coa.pop.driftlens.credential.integration;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.credential.dto.CredentialRequest;
import com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.support.configuration.TestAuthenticationConfiguration;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
    properties = {
      "spring.quartz.auto-startup=false",
      "logging.level.root=WARN",
      "driftlens.auth.directory=target/credential-test-security"
    })
@Import(TestAuthenticationConfiguration.class)
@Transactional
class CredentialIntegrationTest {
  @Autowired CredentialService service;
  @Autowired JdbcClient jdbc;
  UUID tenant;
  AccessScope scope;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    PostgresTestDatabase.configure(r);
  }

  @BeforeEach
  void setup() {
    tenant = UUID.randomUUID();
    scope = new AccessScope(tenant, List.of(), "admin");
    jdbc.sql("INSERT INTO pop_driftlens_svc.tenant(id,name) VALUES (:id,'credentials-test')")
        .param("id", tenant)
        .update();
  }

  CredentialRequest request(String value, boolean enabled, Instant expires) {
    return new CredentialRequest(
        "Read-only token", "DYNATRACE", "API_TOKEN", value, enabled, expires);
  }

  @Test
  void storesOnlyCiphertextAndListsOnlyMetadata() {
    UUID id = service.save(scope, null, request("test-token-sensitive", true, null));
    assertThat(service.useSecret(tenant, id, "DYNATRACE", "API_TOKEN"))
        .isEqualTo("test-token-sensitive");
    String metadata = Json.write(service.list(scope, "", "", "", null, 100));
    assertThat(metadata)
        .contains("Read-only token")
        .doesNotContain("test-token-sensitive", "ciphertext", "nonce", "secret");
    byte[] stored =
        jdbc.sql("SELECT ciphertext FROM pop_driftlens_svc.provider_credential WHERE id=:id")
            .param("id", id)
            .query(byte[].class)
            .single();
    assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
        .doesNotContain("test-token-sensitive");
  }

  @Test
  void replacesTokensAndAllowsMetadataEditsWithoutTheOldValue() {
    UUID id = service.save(scope, null, request("first-test-token", true, null));
    service.save(scope, id, request(null, true, null));
    assertThat(service.useSecret(tenant, id, "DYNATRACE", "API_TOKEN"))
        .isEqualTo("first-test-token");
    service.save(scope, id, request("second-test-token", true, null));
    assertThat(service.useSecret(tenant, id, "DYNATRACE", "API_TOKEN"))
        .isEqualTo("second-test-token");
  }

  @Test
  void forbidsCrossTenantWrongKindDisabledAndExpiredUse() {
    UUID id = service.save(scope, null, request("test-token-sensitive", true, null));
    assertThatThrownBy(() -> service.useSecret(UUID.randomUUID(), id, "DYNATRACE", "API_TOKEN"))
        .isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
    assertThatThrownBy(() -> service.useSecret(tenant, id, "DYNATRACE", "PLATFORM_TOKEN"))
        .isInstanceOf(IllegalArgumentException.class);
    service.save(scope, id, request(null, false, null));
    assertThatThrownBy(() -> service.useSecret(tenant, id, "DYNATRACE", "API_TOKEN"))
        .isInstanceOf(IllegalArgumentException.class);
    service.save(scope, id, request(null, true, Instant.now().minusSeconds(60)));
    assertThatThrownBy(() -> service.useSecret(tenant, id, "DYNATRACE", "API_TOKEN"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsClassicTokensForPlatformAndNeverIncludesValuesInRequestToString() {
    var request =
        new CredentialRequest(
            "Wrong kind",
            "DYNATRACE",
            "PLATFORM_TOKEN",
            "dt0c01.test-placeholder-value",
            true,
            null);
    assertThatThrownBy(() -> service.save(scope, null, request))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(request.toString()).doesNotContain("test-placeholder");
  }
}
