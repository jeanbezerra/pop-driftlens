package com.porto.ciops.coa.pop.driftlens.temporalversioning.service;

import com.porto.ciops.coa.pop.driftlens.changedetection.model.ChangedAttribute;
import com.porto.ciops.coa.pop.driftlens.changedetection.model.DetectedChange;
import com.porto.ciops.coa.pop.driftlens.changedetection.repository.ChangeRepository;
import com.porto.ciops.coa.pop.driftlens.changedetection.service.JsonPatch;
import com.porto.ciops.coa.pop.driftlens.normalization.service.NormalizationPolicyService;
import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.outbox.model.OutboxEvent;
import com.porto.ciops.coa.pop.driftlens.outbox.repository.OutboxRepository;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.relationship.model.ObservedEntity;
import com.porto.ciops.coa.pop.driftlens.relationship.service.RelationshipService;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.exception.StaleObservationException;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.VersionClosure;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.model.EntityIdentity;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.model.EntityObservationUpdate;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.model.EntityVersion;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.repository.EntityVersionRepository;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.repository.TemporalEntityRepository;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.*;

@Service
public class TemporalVersioningService {
    private final TemporalEntityRepository entities;
    private final EntityVersionRepository versions;
    private final ChangeRepository changes;
    private final OutboxRepository outbox;
    private final NormalizationPolicyService policies;
    private final PayloadNormalizer normalizer;
    private final RelationshipService relationships;
    private final MeterRegistry metrics;

    public TemporalVersioningService(
            TemporalEntityRepository entities,
            EntityVersionRepository versions,
            ChangeRepository changes,
            OutboxRepository outbox,
            NormalizationPolicyService policies,
            PayloadNormalizer normalizer,
            RelationshipService relationships,
            MeterRegistry metrics) {
        this.entities = entities;
        this.versions = versions;
        this.changes = changes;
        this.outbox = outbox;
        this.policies = policies;
        this.normalizer = normalizer;
        this.relationships = relationships;
        this.metrics = metrics;
    }

    @Transactional
    public void apply(ObservationScope scope, List<ProviderObservation> observations) {
        apply(scope, observations, false);
    }

    private void apply(
            ObservationScope scope, List<ProviderObservation> observations, boolean deleted) {
        if (observations.isEmpty()) return;
        entities.insertIdentities(
                observations.stream()
                        .map(
                                o ->
                                        new EntityIdentity(
                                                UUID.randomUUID(),
                                                scope.tenant(),
                                                scope.provider(),
                                                scope.environment(),
                                                scope.domain(),
                                                o.externalId()))
                        .toList());
        var identities =
                entities.lockIdentities(
                        scope, observations.stream().map(ProviderObservation::externalId).toList());
        var entityIds = new ArrayList<>(identities.values());
        var current = versions.findCurrent(entityIds);
        var lastKnowledge = entities.findLastKnowledge(entityIds);
        var policy = policies.current(scope.tenant(), scope.domain());
        String normalizerVersion = PayloadNormalizer.VERSION + ":" + policy.version();
        var closures = new ArrayList<VersionClosure>();
        var newVersions = new ArrayList<EntityVersion>();
        var newChanges = new ArrayList<DetectedChange>();
        var attributes = new ArrayList<ChangedAttribute>();
        var events = new ArrayList<OutboxEvent>();
        var observed = new ArrayList<EntityObservationUpdate>();
        var resolved = new ArrayList<ObservedEntity>();
        for (ProviderObservation observation : observations) {
            UUID entity = identities.get(observation.externalId());
            var previous = current.get(entity);
            JsonNode payload = normalizer.normalize(scope.domain(), observation.payload(), policy);
            String hash = Json.hash(Json.write(payload));
            Instant last = lastKnowledge.get(entity);
            if (last != null && scope.at().isBefore(last)) throw new StaleObservationException();
            boolean same =
                    previous != null
                            && previous.hash().equals(hash)
                            && previous.deleted() == deleted
                            && previous.normalizer().equals(normalizerVersion)
                            && previous.schema().equals(observation.schemaVersion());
            if (previous != null && !scope.at().isAfter(previous.from()) && !same)
                throw new StaleObservationException();
            if (deleted && previous != null && previous.deleted()) continue;
            observed.add(
                    new EntityObservationUpdate(
                            entity,
                            scope.at(),
                            scope.execution(),
                            scope.collection(),
                            deleted ? "DELETED" : "ACTIVE"));
            resolved.add(new ObservedEntity(entity, observation));
            if (same) {
                count(scope, "NO_CHANGE");
                continue;
            }
            UUID version = UUID.randomUUID(), change = UUID.randomUUID();
            boolean technical =
                    previous != null
                            && (!previous.normalizer().equals(normalizerVersion)
                                    || !previous.schema().equals(observation.schemaVersion()));
            String operation =
                    previous == null
                            ? "CREATED"
                            : deleted ? "DELETED" : previous.deleted() ? "REACTIVATED" : "UPDATED";
            JsonNode before = previous == null ? null : previous.payload();
            var patch = JsonPatch.between(before, payload);
            if (previous != null) closures.add(new VersionClosure(previous.id(), scope.at()));
            newVersions.add(
                    new EntityVersion(
                            version,
                            scope.tenant(),
                            entity,
                            previous == null ? 1 : previous.version() + 1,
                            payload,
                            hash,
                            scope.at(),
                            scope.at(),
                            observation.sourceModifiedAt(),
                            scope.execution(),
                            normalizerVersion,
                            observation.schemaVersion(),
                            deleted,
                            previous == null ? null : previous.id()));
            newChanges.add(
                    new DetectedChange(
                            change,
                            scope.tenant(),
                            entity,
                            previous == null ? null : previous.id(),
                            version,
                            operation,
                            scope.at(),
                            patch,
                            technical,
                            "ENTITY",
                            null,
                            null));
            int ordinal = 0;
            for (JsonNode item : patch) {
                String path = item.path("path").asText();
                JsonNode oldValue =
                        before == null ? null : path.isEmpty() ? before : before.at(path);
                attributes.add(
                        new ChangedAttribute(
                                change,
                                ordinal++,
                                path,
                                item.path("op").asText(),
                                oldValue,
                                item.has("value") ? item.path("value") : null,
                                technical ? "TECHNICAL" : "STRUCTURAL"));
            }
            events.add(
                    new OutboxEvent(
                            UUID.randomUUID(),
                            scope.tenant(),
                            "ASSESS_CHANGE",
                            change,
                            Json.read("{}")));
            count(scope, operation);
        }
        versions.close(closures);
        versions.insert(newVersions);
        changes.insertChanges(newChanges);
        changes.insertAttributes(attributes);
        outbox.insert(events);
        entities.updateObservations(observed);
        relationships.apply(scope, resolved, deleted);
    }

    private void count(ObservationScope scope, String operation) {
        metrics.counter(
                        "driftlens.entities",
                        "operation",
                        operation,
                        "domain",
                        scope.domain().name())
                .increment();
    }

    @Transactional
    public void confirmDeletion(ObservationScope scope, ProviderObservation observation) {
        apply(scope, List.of(observation), true);
    }
}
