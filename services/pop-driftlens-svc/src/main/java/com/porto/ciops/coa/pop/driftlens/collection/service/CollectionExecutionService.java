package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.collection.model.RawObjectMetadata;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionCheckpointRepository;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionExecutionRepository;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionStagingRepository;
import com.porto.ciops.coa.pop.driftlens.indicator.service.IndicatorSnapshotService;
import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderLink;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.service.TemporalVersioningService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class CollectionExecutionService {
    private final CollectionExecutionRepository executions;
    private final CollectionStagingRepository staging;
    private final CollectionCheckpointRepository checkpoints;
    private final CollectionReconciliationService reconciliation;
    private final TemporalVersioningService temporal;
    private final PayloadNormalizer normalizer;
    private final IndicatorSnapshotService indicators;

    public CollectionExecutionService(
            CollectionExecutionRepository executions,
            CollectionStagingRepository staging,
            CollectionCheckpointRepository checkpoints,
            CollectionReconciliationService reconciliation,
            TemporalVersioningService temporal,
            PayloadNormalizer normalizer,
            IndicatorSnapshotService indicators) {
        this.executions = executions;
        this.staging = staging;
        this.checkpoints = checkpoints;
        this.reconciliation = reconciliation;
        this.temporal = temporal;
        this.normalizer = normalizer;
        this.indicators = indicators;
    }

    @Transactional
    public Optional<UUID> claim() {
        return executions.claim();
    }

    @Transactional
    public void stage(UUID execution, int page, ProviderPage data, RawObjectMetadata raw) {
        ensureRunning(execution);
        var safe = new ArrayList<ProviderObservation>();
        for (var observation : data.observations()) {
            var links =
                    observation.links().stream()
                            .map(
                                    link ->
                                            new ProviderLink(
                                                    link.targetId(),
                                                    link.targetDomain(),
                                                    link.type(),
                                                    link.origin(),
                                                    normalizer.sanitize(link.metadata())))
                            .toList();
            safe.add(
                    new ProviderObservation(
                            observation.externalId(),
                            normalizer.sanitize(observation.payload()),
                            observation.schemaVersion(),
                            observation.sourceModifiedAt(),
                            links));
        }
        staging.upsert(execution, safe);
        checkpoints.insert(execution, page, data.operation(), raw);
        executions.incrementPages(execution);
    }

    @Transactional
    public boolean promote(ObservationScope scope) {
        ensureRunning(scope.execution());
        var observations = staging.lockPending(scope.execution(), 200);
        if (observations.isEmpty()) return false;
        temporal.apply(scope, observations);
        staging.markProcessed(
                scope.execution(),
                observations.stream().map(ProviderObservation::externalId).toList());
        executions.incrementProcessed(scope.execution(), observations.size());
        return true;
    }

    @Transactional
    public void finish(ObservationScope scope) {
        ensureRunning(scope.execution());
        if (!executions.canComplete(scope.execution()))
            throw new IllegalStateException("INCOMPLETE_COLLECTION");
        reconciliation.reconcile(scope);
        executions.complete(scope.execution());
        checkpoints.markProcessed(scope.execution());
        indicators.capture(scope);
    }

    private void ensureRunning(UUID execution) {
        if (!executions.lockRunnable(execution)) throw new CollectionCancelledException();
    }
}
