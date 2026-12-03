package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionExecutionContext;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionExecutionRepository;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionStagingRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class CollectionReplayService {
    private final CollectionExecutionRepository executions;
    private final CollectionStagingRepository staging;

    public CollectionReplayService(
            CollectionExecutionRepository executions, CollectionStagingRepository staging) {
        this.executions = executions;
        this.staging = staging;
    }

    @Transactional
    public Instant prepare(UUID execution, CollectionExecutionContext context) {
        var source =
                executions.findReplaySource(
                        context.tenant(), context.collection(), context.parent());
        if (!source.config().equals(context.config()))
            throw new IllegalArgumentException("REPLAY_SCOPE_CHANGED");
        if (staging.count(context.parent()) != source.stagedCount())
            throw new IllegalStateException("REPLAY_SOURCE_EXPIRED");
        staging.copy(context.parent(), execution);
        executions.assignObservationTime(execution, source.observedAt());
        return source.observedAt();
    }
}
