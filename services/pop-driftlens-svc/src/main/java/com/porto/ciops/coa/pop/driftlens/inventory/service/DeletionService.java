package com.porto.ciops.coa.pop.driftlens.inventory.service;

import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionExecutionRepository;
import com.porto.ciops.coa.pop.driftlens.inventory.repository.DeletionRepository;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.service.TemporalVersioningService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class DeletionService {
    private final DeletionRepository repository;
    private final CollectionExecutionRepository executions;
    private final InventoryQueryService inventory;
    private final TemporalVersioningService writer;
    private final AdministrativeAuditService audit;

    public DeletionService(
            DeletionRepository repository,
            CollectionExecutionRepository executions,
            InventoryQueryService inventory,
            TemporalVersioningService writer,
            AdministrativeAuditService audit) {
        this.repository = repository;
        this.executions = executions;
        this.inventory = inventory;
        this.writer = writer;
        this.audit = audit;
    }

    @Transactional
    public void confirm(AccessScope scope, UUID id, String reason) {
        var entity = inventory.entity(scope, id);
        var observation = repository.lockObservation(id);
        if (executions.hasInFlight(observation.collection()))
            throw new IllegalArgumentException("Collection is running");
        var config = observation.config();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        int minimum = Math.max(1, config.path("deletionMinimumMissing").asInt(3));
        long tolerance = Math.max(60, config.path("deletionToleranceSeconds").asLong(1800));
        if (observation.missingCount() < minimum
                || observation.missingSince() == null
                || observation.missingSince().plusSeconds(tolerance).isAfter(now))
            throw new IllegalArgumentException("Deletion tolerance has not elapsed");
        UUID execution = UUID.randomUUID();
        repository.insertConfirmationExecution(
                execution, scope.tenantId(), observation.collection(), now, Json.write(config));
        var current = repository.findCurrent(id);
        writer.confirmDeletion(
                new ObservationScope(
                        scope.tenantId(),
                        (String) entity.get("provider_id"),
                        (UUID) entity.get("environment_id"),
                        observation.collection(),
                        execution,
                        DomainType.valueOf((String) entity.get("domain")),
                        now),
                new ProviderObservation(
                        (String) entity.get("external_id"),
                        current.payload(),
                        current.schemaVersion(),
                        null,
                        List.of()));
        audit.record(
                scope,
                "MANUAL_DELETION_CONFIRMATION",
                id,
                Json.MAPPER.createObjectNode().put("reason", reason));
    }
}
