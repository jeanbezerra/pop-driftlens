package com.porto.ciops.coa.pop.driftlens.credential.crypto;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.credential.model.EncryptedSecret;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;

class CredentialCipherTest {
  final CredentialCipher cipher = new CredentialCipher(new byte[32]);

  @Test
  void roundTripsWithAuthenticatedContextWithoutStoringPlaintext() {
    var sealed = cipher.encrypt("test-token-sensitive", "tenant|id|provider|kind");
    assertThat(new String(sealed.ciphertext(), StandardCharsets.ISO_8859_1))
        .doesNotContain("test-token-sensitive");
    assertThat(cipher.decrypt(sealed, "tenant|id|provider|kind")).isEqualTo("test-token-sensitive");
  }

  @Test
  void usesADifferentNonceAndCiphertextForEveryWrite() {
    var a = cipher.encrypt("same-test-token", "same-context");
    var b = cipher.encrypt("same-test-token", "same-context");
    assertThat(a.nonce()).isNotEqualTo(b.nonce());
    assertThat(a.ciphertext()).isNotEqualTo(b.ciphertext());
  }

  @Test
  void rejectsSwappedTenantsRowsAndCredentialKinds() {
    var sealed = cipher.encrypt("test-token-sensitive", "tenant-a|id-a|provider|kind");
    assertThatThrownBy(() -> cipher.decrypt(sealed, "tenant-b|id-a|provider|kind"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> cipher.decrypt(sealed, "tenant-a|id-b|provider|kind"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void rejectsCiphertextTampering() {
    var sealed = cipher.encrypt("test-token-sensitive", "context");
    byte[] corrupt = sealed.ciphertext().clone();
    corrupt[0] ^= 1;
    assertThatThrownBy(
            () ->
                cipher.decrypt(
                    new EncryptedSecret(sealed.keyId(), sealed.nonce(), corrupt), "context"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void rejectsWrongKeysAndKeyLengths() {
    assertThatIllegalArgumentException().isThrownBy(() -> new CredentialCipher(new byte[16]));
    var sealed = cipher.encrypt("test-token-sensitive", "context");
    byte[] key = new byte[32];
    key[0] = 1;
    assertThatThrownBy(() -> new CredentialCipher(key).decrypt(sealed, "context"))
        .isInstanceOf(IllegalStateException.class);
  }
}
