package com.porto.ciops.coa.pop.driftlens.provider.authentication;

public interface SecretResolver {

    String resolve(String reference);
}
