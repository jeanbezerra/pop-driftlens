package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionExecutionContext;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionExecutionRepository;
import com.porto.ciops.coa.pop.driftlens.collection.storage.RawStore;
import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;

import org.slf4j.*;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class CollectionWorker {
    private static final Logger LOG = LoggerFactory.getLogger(CollectionWorker.class);
    private final CollectionExecutionRepository executions;
    private final CollectionExecutionService lifecycle;
    private final CollectionReplayService replay;
    private final List<ProviderConnector> connectors;
    private final RawStore raw;
    private final MeterRegistry metrics;
    private final ObservationRegistry traces;

    public CollectionWorker(
            CollectionExecutionRepository executions,
            CollectionExecutionService lifecycle,
            CollectionReplayService replay,
            List<ProviderConnector> connectors,
            RawStore raw,
            MeterRegistry metrics,
            ObservationRegistry traces) {
        this.executions = executions;
        this.lifecycle = lifecycle;
        this.replay = replay;
        this.connectors = connectors;
        this.raw = raw;
        this.metrics = metrics;
        this.traces = traces;
    }

    public void next() {
        lifecycle.claim().ifPresent(this::run);
    }

    private void run(UUID execution) {
        var trace = io.micrometer.observation.Observation.start("driftlens.collection", traces);
        try (var ignored = trace.openScope();
                var mdc = MDC.putCloseable("collectionExecutionId", execution.toString())) {
            var context = executions.findContext(execution);
            if (!context.enabled()) throw new IllegalStateException("ENVIRONMENT_DISABLED");
            var at = context.observedAt();
            if (context.mode().equals("REPROCESSING")) at = replay.prepare(execution, context);
            else collect(execution, context);
            executions.markDownloadComplete(execution);
            var scope =
                    new ObservationScope(
                            context.tenant(),
                            context.provider(),
                            context.environment(),
                            context.collection(),
                            execution,
                            context.domain(),
                            at);
            while (Boolean.TRUE.equals(
                    io.micrometer.observation.Observation.createNotStarted(
                                    "driftlens.temporal.batch", traces)
                            .observe(() -> lifecycle.promote(scope)))) {}
            lifecycle.finish(scope);
            metrics.counter(
                            "driftlens.collections",
                            "status",
                            "COMPLETED",
                            "domain",
                            context.domain().name())
                    .increment();
            LOG.info("Collection completed");
        } catch (Exception failure) {
            boolean cancelled = failure instanceof CollectionCancelledException;
            String code = CollectionFailureClassifier.code(failure);
            executions.fail(execution, cancelled, code);
            metrics.counter("driftlens.collections", "status", "FAILED").increment();
            metrics.counter("driftlens.errors", "kind", code).increment();
            LOG.warn(
                    "Collection stopped: {} ({}, {})",
                    code,
                    execution,
                    failure.getClass().getSimpleName());
            trace.error(new IllegalStateException(code));
        } finally {
            trace.stop();
        }
    }

    private void collect(UUID execution, CollectionExecutionContext context) {
        var connector =
                connectors.stream()
                        .filter(
                                c ->
                                        c.provider().equals(context.provider())
                                                && c.domain() == context.domain())
                        .findFirst()
                        .orElseThrow();
        var request =
                new CollectionContext(
                        context.tenant(),
                        context.environment(),
                        execution,
                        context.baseUrl(),
                        context.secretRef(),
                        context.config());
        int[] page = {0};
        connector.collect(
                request,
                data ->
                        io.micrometer.observation.Observation.createNotStarted(
                                        "driftlens.collection.page", traces)
                                .observe(
                                        () -> {
                                            var stored =
                                                    raw.write(
                                                            context.provider(),
                                                            context.tenant(),
                                                            context.environment(),
                                                            context.domain().name(),
                                                            execution,
                                                            ++page[0],
                                                            data.operation(),
                                                            data.raw());
                                            lifecycle.stage(execution, page[0], data, stored);
                                        }));
    }
}
