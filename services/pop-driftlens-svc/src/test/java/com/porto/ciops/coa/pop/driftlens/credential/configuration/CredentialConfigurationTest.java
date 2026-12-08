package com.porto.ciops.coa.pop.driftlens.credential.configuration;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.credential.repository.CredentialRepository;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class CredentialConfigurationTest {
  @TempDir Path directory;
  final CredentialRepository repository = mock(CredentialRepository.class);

  @Test
  void reusesTheIgnoredDevelopmentKey() {
    var env = new MockEnvironment();
    env.setActiveProfiles("dev");
    var config = new CredentialConfiguration();
    String file = directory.resolve("key").toString();
    var first = config.credentialCipher(repository, env, "", file);
    var sealed = first.encrypt("test-token-sensitive", "context");
    var second = config.credentialCipher(repository, env, "", file);
    assertThat(second.decrypt(sealed, "context")).isEqualTo("test-token-sensitive");
  }

  @Test
  void neverReplacesALostKeyWhenEncryptedCredentialsExist() {
    when(repository.count()).thenReturn(1L);
    var env = new MockEnvironment();
    env.setActiveProfiles("dev");
    assertThatThrownBy(
            () ->
                new CredentialConfiguration()
                    .credentialCipher(repository, env, "", directory.resolve("missing").toString()))
        .hasMessageContaining("Credential encryption key is required");
  }

  @Test
  void requiresProvisionedKeyOutsideDevelopment() {
    var env = new MockEnvironment();
    env.setActiveProfiles("prd");
    assertThatThrownBy(
            () ->
                new CredentialConfiguration()
                    .credentialCipher(repository, env, "", directory.resolve("missing").toString()))
        .hasMessageContaining("Credential encryption key is required");
  }

  @Test
  void rejectsAChangedMasterKeyBeforeStartingTheService() {
    when(repository.containsAnotherKey(anyString())).thenReturn(true);
    var env = new MockEnvironment();
    env.setActiveProfiles("prd");
    String encoded = java.util.Base64.getEncoder().encodeToString(new byte[32]);
    assertThatThrownBy(
            () ->
                new CredentialConfiguration()
                    .credentialCipher(
                        repository, env, encoded, directory.resolve("unused").toString()))
        .hasMessageContaining("does not match the database");
  }
}
