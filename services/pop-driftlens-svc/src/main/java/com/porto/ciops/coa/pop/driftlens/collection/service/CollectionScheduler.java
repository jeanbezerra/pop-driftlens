package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionSubmission;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionConfiguration;
import com.porto.ciops.coa.pop.driftlens.collection.queue.ExecutionQueue;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionDefinitionRepository;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionExecutionRepository;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionStagingRepository;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class CollectionScheduler {
    private final CollectionDefinitionRepository definitions;
    private final CollectionExecutionRepository executions;
    private final CollectionStagingRepository staging;
    private final ExecutionQueue queue;

    public CollectionScheduler(
            CollectionDefinitionRepository definitions,
            CollectionExecutionRepository executions,
            CollectionStagingRepository staging,
            ExecutionQueue queue) {
        this.definitions = definitions;
        this.executions = executions;
        this.staging = staging;
        this.queue = queue;
    }

    @Transactional
    public void enqueueDue() {
        executions.expireLeases();
        for (var definition : definitions.lockDue()) {
            queue.submit(
                    new CollectionSubmission(
                            UUID.randomUUID(),
                            (UUID) definition.get("tenant_id"),
                            (UUID) definition.get("id"),
                            "FULL_SYNC",
                            null,
                            CollectionConfiguration.snapshot(
                                    (String) definition.get("domain"), (UUID) definition.get("environment_id"),
                                    Json.read((String) definition.get("config")), java.time.Instant.now())));
            definitions.advanceNextRun((UUID) definition.get("id"));
        }
    }

    @Transactional
    public void expireStaging(int retentionDays) {
        if (retentionDays < 1) throw new IllegalArgumentException();
        staging.expire(retentionDays);
    }
}
