package com.porto.ciops.coa.pop.driftlens.collection.job;

import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionWorker;

import org.quartz.*;

@DisallowConcurrentExecution
public class CollectionExecutionJob implements Job {
    private final CollectionWorker worker;

    public CollectionExecutionJob(CollectionWorker worker) {
        this.worker = worker;
    }

    public void execute(JobExecutionContext context) {
        worker.next();
    }
}
