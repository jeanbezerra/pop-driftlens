package com.porto.ciops.coa.pop.driftlens.assessment.service;

import com.porto.ciops.coa.pop.driftlens.outbox.repository.OutboxRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class AssessmentOutboxWorker {
    private final OutboxRepository outbox;
    private final AssessmentEvaluationService evaluations;
    private final TransactionTemplate transactions;

    public AssessmentOutboxWorker(
            OutboxRepository outbox,
            AssessmentEvaluationService evaluations,
            PlatformTransactionManager manager) {
        this.outbox = outbox;
        this.evaluations = evaluations;
        this.transactions = new TransactionTemplate(manager);
    }

    public void drain() {
        for (int count = 0; count < 100; count++) {
            var claimed = new AtomicReference<UUID>();
            try {
                Boolean found =
                        transactions.execute(
                                status -> {
                                    var next = outbox.lockNext();
                                    if (next.isEmpty()) return false;
                                    var event = next.get();
                                    claimed.set(event.id());
                                    var payload = event.payload();
                                    UUID run =
                                            payload.has("runId")
                                                    ? UUID.fromString(
                                                            payload.path("runId").asText())
                                                    : event.id();
                                    evaluations.evaluateChange(
                                            event.tenant(), event.aggregate(), run);
                                    outbox.markProcessed(event.id());
                                    return true;
                                });
                if (!Boolean.TRUE.equals(found)) return;
            } catch (RuntimeException failure) {
                if (claimed.get() != null) outbox.postpone(claimed.get());
            }
        }
    }
}
