package com.porto.ciops.coa.pop.driftlens.credential.configuration;

import com.porto.ciops.coa.pop.driftlens.credential.crypto.CredentialCipher;
import com.porto.ciops.coa.pop.driftlens.credential.repository.CredentialRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
public class CredentialConfiguration {
  @Bean
  @DependsOnDatabaseInitialization
  CredentialCipher credentialCipher(
      CredentialRepository repository,
      Environment environment,
      @Value("${driftlens.credentials.key:}") String configured,
      @Value(
              "${driftlens.credentials.key-file:${driftlens.auth.directory:.security}/credential-master.key}")
          String file) {
    String encoded = configured.strip();
    if (encoded.isEmpty()) {
      Path path = Path.of(file).toAbsolutePath().normalize();
      try {
        if (!Files.exists(path)) {
          if (!environment.matchesProfiles("dev") || repository.count() > 0)
            throw new IllegalStateException(
                "Credential encryption key is required; restore the existing key or configure"
                    + " CREDENTIAL_ENCRYPTION_KEY");
          Files.createDirectories(path.getParent());
          byte[] bytes = new byte[32];
          new SecureRandom().nextBytes(bytes);
          try {
            if (Files.getFileStore(path.getParent()).supportsFileAttributeView("posix"))
              Files.createFile(
                  path,
                  PosixFilePermissions.asFileAttribute(
                      PosixFilePermissions.fromString("rw-------")));
            else Files.createFile(path);
            Files.writeString(
                path,
                Base64.getEncoder().encodeToString(bytes),
                StandardCharsets.US_ASCII,
                StandardOpenOption.WRITE);
          } catch (FileAlreadyExistsException concurrent) {
          } finally {
            Arrays.fill(bytes, (byte) 0);
          }
        }
        if (!Files.isRegularFile(path) || Files.size(path) > 128)
          throw new IllegalStateException("Invalid credential key file");
        encoded = Files.readString(path, StandardCharsets.US_ASCII).strip();
      } catch (java.io.IOException e) {
        throw new IllegalStateException("Credential encryption key is unavailable");
      }
    }
    byte[] key;
    try {
      key = Base64.getDecoder().decode(encoded);
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("Credential key must be Base64 of 32 random bytes");
    }
    try {
      var cipher = new CredentialCipher(key);
      if (repository.containsAnotherKey(cipher.keyId()))
        throw new IllegalStateException(
            "Credential encryption key does not match the database; restore the existing key");
      return cipher;
    } finally {
      Arrays.fill(key, (byte) 0);
    }
  }
}
