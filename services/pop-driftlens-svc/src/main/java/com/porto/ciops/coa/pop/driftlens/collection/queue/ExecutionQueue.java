package com.porto.ciops.coa.pop.driftlens.collection.queue;

import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionSubmission;

/**
 * Durable submission contract. A broker adapter must use an outbox, never publish before commit.
 */
public interface ExecutionQueue {

    void submit(CollectionSubmission request);
}
