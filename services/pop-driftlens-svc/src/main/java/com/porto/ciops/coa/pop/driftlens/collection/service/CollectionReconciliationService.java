package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.changedetection.model.DetectedChange;
import com.porto.ciops.coa.pop.driftlens.changedetection.repository.ChangeRepository;
import com.porto.ciops.coa.pop.driftlens.collection.model.MissingEntity;
import com.porto.ciops.coa.pop.driftlens.collection.repository.ReconciliationRepository;
import com.porto.ciops.coa.pop.driftlens.outbox.model.OutboxEvent;
import com.porto.ciops.coa.pop.driftlens.outbox.repository.OutboxRepository;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.repository.EntityVersionRepository;

import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class CollectionReconciliationService {
    private final ReconciliationRepository repository;
    private final EntityVersionRepository versions;
    private final ChangeRepository changes;
    private final OutboxRepository outbox;

    public CollectionReconciliationService(
            ReconciliationRepository repository,
            EntityVersionRepository versions,
            ChangeRepository changes,
            OutboxRepository outbox) {
        this.repository = repository;
        this.versions = versions;
        this.changes = changes;
        this.outbox = outbox;
    }

    public void reconcile(ObservationScope scope) {
        var firstMissing =
                repository.markMissing(scope).stream().filter(m -> m.missingCount() == 1).toList();
        if (firstMissing.isEmpty()) return;
        var current =
                versions.findCurrent(firstMissing.stream().map(MissingEntity::entity).toList());
        var events = new ArrayList<OutboxEvent>();
        var detected = new ArrayList<DetectedChange>();
        for (var missing : firstMissing) {
            UUID change = UUID.randomUUID();
            detected.add(
                    new DetectedChange(
                            change,
                            scope.tenant(),
                            missing.entity(),
                            null,
                            current.get(missing.entity()).id(),
                            "MISSING",
                            scope.at(),
                            Json.read("[]"),
                            false,
                            "ENTITY",
                            null,
                            null));
            events.add(
                    new OutboxEvent(
                            UUID.randomUUID(),
                            scope.tenant(),
                            "ASSESS_CHANGE",
                            change,
                            Json.read("{}")));
        }
        changes.insertChanges(detected);
        outbox.insert(events);
    }
}
