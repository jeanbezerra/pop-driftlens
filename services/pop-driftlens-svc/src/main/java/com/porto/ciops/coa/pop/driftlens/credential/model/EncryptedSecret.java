package com.porto.ciops.coa.pop.driftlens.credential.model;

public record EncryptedSecret(String keyId, byte[] nonce, byte[] ciphertext) {}
