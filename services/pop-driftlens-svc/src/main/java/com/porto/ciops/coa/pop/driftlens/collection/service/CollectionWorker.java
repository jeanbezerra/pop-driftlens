package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionExecutionContext;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionExecutionRepository;
import com.porto.ciops.coa.pop.driftlens.collection.storage.RawStore;
import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;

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

    public CollectionWorker(
            CollectionExecutionRepository executions,
            CollectionExecutionService lifecycle,
            CollectionReplayService replay,
            List<ProviderConnector> connectors,
            RawStore raw) {
        this.executions = executions;
        this.lifecycle = lifecycle;
        this.replay = replay;
        this.connectors = connectors;
        this.raw = raw;
    }

    public void next() {
        lifecycle.claim().ifPresent(this::run);
    }

    private void run(UUID execution) {
        try (var mdc = MDC.putCloseable("collectionExecutionId", execution.toString())) {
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
            while (lifecycle.promote(scope)) {}
            lifecycle.finish(scope);
            LOG.info("Collection completed: {}", execution);
        } catch (Exception failure) {
            boolean cancelled = failure instanceof CollectionCancelledException;
            String code = CollectionFailureClassifier.code(failure);
            executions.fail(execution, cancelled, code);
            LOG.warn(
                    "Collection stopped: {} ({}, {})",
                    code,
                    execution,
                    failure.getClass().getSimpleName());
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
                data -> {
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
                });
    }
}
