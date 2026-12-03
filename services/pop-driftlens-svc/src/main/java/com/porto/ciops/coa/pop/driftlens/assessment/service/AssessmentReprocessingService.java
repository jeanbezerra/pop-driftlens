package com.porto.ciops.coa.pop.driftlens.assessment.service;

import com.porto.ciops.coa.pop.driftlens.assessment.repository.AssessmentResultRepository;
import com.porto.ciops.coa.pop.driftlens.outbox.model.OutboxEvent;
import com.porto.ciops.coa.pop.driftlens.outbox.repository.OutboxRepository;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class AssessmentReprocessingService {
    private final AssessmentResultRepository results;
    private final OutboxRepository outbox;
    private final AdministrativeAuditService audit;

    public AssessmentReprocessingService(
            AssessmentResultRepository results,
            OutboxRepository outbox,
            AdministrativeAuditService audit) {
        this.results = results;
        this.outbox = outbox;
        this.audit = audit;
    }

    @Transactional
    public UUID reprocess(AccessScope scope, UUID after, int limit) {
        if (limit < 1 || limit > 1000) throw new IllegalArgumentException();
        UUID run = UUID.randomUUID();
        var changes = results.findChangesForReprocessing(scope, after, limit);
        outbox.insert(
                changes.stream()
                        .map(
                                change ->
                                        new OutboxEvent(
                                                UUID.randomUUID(),
                                                scope.tenantId(),
                                                "ASSESS_CHANGE",
                                                change,
                                                Json.MAPPER.valueToTree(Map.of("runId", run))))
                        .toList());
        audit.record(scope, "REPROCESS_ASSESSMENTS", run);
        return run;
    }
}
