package com.porto.ciops.coa.pop.driftlens.assessment.job;

import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentOutboxWorker;

import org.quartz.*;

@DisallowConcurrentExecution
public class AssessmentOutboxJob implements Job {
    private final AssessmentOutboxWorker worker;

    public AssessmentOutboxJob(AssessmentOutboxWorker worker) {
        this.worker = worker;
    }

    public void execute(JobExecutionContext context) {
        worker.drain();
    }
}
