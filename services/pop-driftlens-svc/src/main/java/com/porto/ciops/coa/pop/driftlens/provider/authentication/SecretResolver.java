package com.porto.ciops.coa.pop.driftlens.provider.authentication;

public interface SecretResolver {

  String resolve(String reference);

  default String resolve(java.util.UUID tenant, String reference, String provider, String kind) {
    return resolve(reference);
  }
}
