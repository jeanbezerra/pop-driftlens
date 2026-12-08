package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

public class PlatformQueryException extends RuntimeException {
  public PlatformQueryException(String code) {
    super(code);
  }
}
