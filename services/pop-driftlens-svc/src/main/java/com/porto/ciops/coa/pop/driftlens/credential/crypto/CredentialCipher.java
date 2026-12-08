package com.porto.ciops.coa.pop.driftlens.credential.crypto;

import com.porto.ciops.coa.pop.driftlens.credential.model.EncryptedSecret;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

public final class CredentialCipher {
  private final SecretKeySpec key;
  private final SecureRandom random = new SecureRandom();
  private final String keyId;

  public CredentialCipher(byte[] bytes) {
    if (bytes.length != 32)
      throw new IllegalArgumentException("Credential key must contain 32 random bytes");
    key = new SecretKeySpec(bytes.clone(), "AES");
    try {
      keyId =
          HexFormat.of()
              .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
              .substring(0, 16);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Credential encryption unavailable");
    }
  }

  public String keyId() {
    return keyId;
  }

  public EncryptedSecret encrypt(String secret, String aad) {
    byte[] nonce = new byte[12];
    random.nextBytes(nonce);
    try {
      var cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, nonce));
      cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
      return new EncryptedSecret(
          keyId, nonce, cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Credential encryption failed");
    }
  }

  public String decrypt(EncryptedSecret stored, String aad) {
    if (!keyId.equals(stored.keyId()) || stored.nonce().length != 12)
      throw new IllegalStateException("Credential encryption key mismatch");
    try {
      var cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, stored.nonce()));
      cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
      byte[] plaintext = cipher.doFinal(stored.ciphertext());
      try {
        return new String(plaintext, StandardCharsets.UTF_8);
      } finally {
        Arrays.fill(plaintext, (byte) 0);
      }
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Credential integrity check failed");
    }
  }
}
