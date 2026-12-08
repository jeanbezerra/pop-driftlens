package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import java.time.Duration;

public final class PlatformQueryBudget {
  private final long deadline = System.nanoTime() + Duration.ofMinutes(3).toNanos();
  private int queries;

  public void check() {
    if (System.nanoTime() >= deadline) throw new PlatformQueryException("QUERY_TIME_BUDGET");
  }

  void reserve() {
    check();
    if (++queries > 8) throw new PlatformQueryException("QUERY_COUNT_BUDGET");
  }
}
