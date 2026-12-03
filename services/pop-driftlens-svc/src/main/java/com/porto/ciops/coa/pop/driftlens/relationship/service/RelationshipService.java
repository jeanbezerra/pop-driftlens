package com.porto.ciops.coa.pop.driftlens.relationship.service;

import com.porto.ciops.coa.pop.driftlens.changedetection.model.ChangedAttribute;
import com.porto.ciops.coa.pop.driftlens.changedetection.model.DetectedChange;
import com.porto.ciops.coa.pop.driftlens.changedetection.repository.ChangeRepository;
import com.porto.ciops.coa.pop.driftlens.changedetection.service.JsonPatch;
import com.porto.ciops.coa.pop.driftlens.outbox.model.OutboxEvent;
import com.porto.ciops.coa.pop.driftlens.outbox.repository.OutboxRepository;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderLink;
import com.porto.ciops.coa.pop.driftlens.relationship.model.ObservedEntity;
import com.porto.ciops.coa.pop.driftlens.relationship.model.RelationshipIdentity;
import com.porto.ciops.coa.pop.driftlens.relationship.model.RelationshipKey;
import com.porto.ciops.coa.pop.driftlens.relationship.model.RelationshipVersion;
import com.porto.ciops.coa.pop.driftlens.relationship.repository.RelationshipRepository;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.exception.StaleObservationException;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.VersionClosure;

import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;

import java.util.*;

@Service
public class RelationshipService {
    private final RelationshipRepository repository;
    private final ChangeRepository changes;
    private final OutboxRepository outbox;

    public RelationshipService(
            RelationshipRepository repository, ChangeRepository changes, OutboxRepository outbox) {
        this.repository = repository;
        this.changes = changes;
        this.outbox = outbox;
    }

    public void apply(ObservationScope scope, List<ObservedEntity> entities, boolean deleted) {
        if (entities.isEmpty()) return;
        var ids = entities.stream().map(ObservedEntity::entity).toList();
        Map<RelationshipKey, ProviderLink> expected = new HashMap<>();
        var identities = new ArrayList<RelationshipIdentity>();
        if (!deleted)
            for (var entity : entities)
                for (var link : entity.observation().links()) {
                    var key =
                            new RelationshipKey(
                                    entity.entity(),
                                    link.targetId(),
                                    link.targetDomain(),
                                    link.type(),
                                    link.origin());
                    expected.put(key, link);
                    identities.add(
                            new RelationshipIdentity(
                                    UUID.randomUUID(),
                                    scope.tenant(),
                                    key.source(),
                                    key.target(),
                                    key.domain(),
                                    key.type(),
                                    key.origin()));
                }
        repository.insertIdentities(identities);
        var rows = repository.findCurrent(ids);
        var closures = new ArrayList<VersionClosure>();
        var versions = new ArrayList<RelationshipVersion>();
        Map<UUID, Map<String, List<JsonNode>>> before = new HashMap<>(), after = new HashMap<>();
        for (var row : rows) {
            var key = row.key();
            var wanted = expected.get(key);
            if (row.version() != null)
                addContext(
                        before,
                        key.source(),
                        key.domain(),
                        key.target(),
                        key.type(),
                        key.origin(),
                        row.metadata());
            if (wanted != null)
                addContext(
                        after,
                        key.source(),
                        key.domain(),
                        key.target(),
                        key.type(),
                        key.origin(),
                        wanted.metadata());
            boolean same =
                    wanted != null
                            && row.version() != null
                            && row.metadata().equals(wanted.metadata());
            if (same) continue;
            if (row.version() != null) {
                if (!scope.at().isAfter(row.validFrom())) throw new StaleObservationException();
                closures.add(new VersionClosure(row.version(), scope.at()));
            }
            if (wanted != null)
                versions.add(
                        new RelationshipVersion(
                                UUID.randomUUID(),
                                row.id(),
                                scope.at(),
                                scope.at(),
                                wanted.metadata()));
        }
        repository.closeVersions(closures);
        repository.insertVersions(versions);
        var newChanges = new ArrayList<DetectedChange>();
        var attributes = new ArrayList<ChangedAttribute>();
        var events = new ArrayList<OutboxEvent>();
        for (var version : repository.findCurrentEntityVersions(ids)) {
            UUID source = version.entity();
            var oldContext = context(before.getOrDefault(source, Map.of()));
            var newContext = context(after.getOrDefault(source, Map.of()));
            var patch = JsonPatch.between(oldContext, newContext);
            if (patch.isEmpty()) continue;
            UUID change = UUID.randomUUID();
            newChanges.add(
                    new DetectedChange(
                            change,
                            scope.tenant(),
                            source,
                            version.version(),
                            version.version(),
                            "UPDATED",
                            scope.at(),
                            patch,
                            false,
                            "RELATIONSHIP",
                            oldContext,
                            newContext));
            int ordinal = 0;
            for (var operation : patch) {
                String path = operation.path("path").asText();
                attributes.add(
                        new ChangedAttribute(
                                change,
                                ordinal++,
                                path,
                                operation.path("op").asText(),
                                oldContext.at(path),
                                operation.has("value") ? operation.path("value") : null,
                                "RELATIONSHIP"));
            }
            events.add(
                    new OutboxEvent(
                            UUID.randomUUID(),
                            scope.tenant(),
                            "ASSESS_CHANGE",
                            change,
                            Json.read("{}")));
        }
        changes.insertChanges(newChanges);
        changes.insertAttributes(attributes);
        outbox.insert(events);
    }

    private void addContext(
            Map<UUID, Map<String, List<tools.jackson.databind.JsonNode>>> contexts,
            UUID source,
            String domain,
            String target,
            String type,
            String origin,
            tools.jackson.databind.JsonNode metadata) {
        var value =
                Json.MAPPER
                        .createObjectNode()
                        .put("targetId", target)
                        .put("type", type)
                        .put("origin", origin)
                        .set("metadata", metadata);
        contexts.computeIfAbsent(source, k -> new TreeMap<>())
                .computeIfAbsent(domain, k -> new ArrayList<>())
                .add(value);
    }

    private tools.jackson.databind.JsonNode context(
            Map<String, List<tools.jackson.databind.JsonNode>> byDomain) {
        var relations = Json.MAPPER.createObjectNode();
        byDomain.forEach(
                (domain, values) -> {
                    var array = Json.MAPPER.createArrayNode();
                    values.stream()
                            .distinct()
                            .sorted(Comparator.comparing(Json::write))
                            .forEach(array::add);
                    relations.set(domain, array);
                });
        return Json.MAPPER.createObjectNode().set("relationships", relations);
    }
}
