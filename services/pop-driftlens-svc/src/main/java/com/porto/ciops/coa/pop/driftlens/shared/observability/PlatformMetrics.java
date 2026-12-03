package com.porto.ciops.coa.pop.driftlens.shared.observability;

import com.porto.ciops.coa.pop.driftlens.shared.observability.repository.PlatformMetricsRepository;

import io.micrometer.core.instrument.*;

import org.springframework.stereotype.Component;

@Component
public class PlatformMetrics {
    public PlatformMetrics(MeterRegistry registry, PlatformMetricsRepository repository) {
        Gauge.builder(
                        "driftlens.collection.backlog",
                        repository,
                        PlatformMetricsRepository::queuedCollections)
                .register(registry);
        Gauge.builder(
                        "driftlens.outbox.backlog",
                        repository,
                        PlatformMetricsRepository::pendingOutbox)
                .register(registry);
        Gauge.builder(
                        "driftlens.collection.freshness.seconds",
                        repository,
                        PlatformMetricsRepository::freshnessSeconds)
                .register(registry);
    }
}
