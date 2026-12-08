package com.porto.ciops.coa.pop.driftlens.collection.job;

import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionScheduler;
import com.porto.ciops.coa.pop.driftlens.collection.storage.RawStore;

import org.quartz.*;
import org.springframework.beans.factory.annotation.Value;

import java.time.*;

@DisallowConcurrentExecution
public class CollectionMaintenanceJob implements Job {
    private final CollectionScheduler scheduler;
    private final RawStore raw;
    private final int retention;
    private final int stagingRetention;
    private final com.porto.ciops.coa.pop.driftlens.kubernetes.service.KubernetesSnapshotService kubernetes;

    public CollectionMaintenanceJob(
            CollectionScheduler scheduler,
            RawStore raw,
            @Value("${driftlens.raw-retention-days:7}") int retention,
            @Value("${driftlens.staging-retention-days:7}") int stagingRetention,
            com.porto.ciops.coa.pop.driftlens.kubernetes.service.KubernetesSnapshotService kubernetes) {
        this.scheduler = scheduler;
        this.raw = raw;
        this.retention = retention;
        this.stagingRetention = stagingRetention;
        this.kubernetes = kubernetes;
    }

    public void execute(JobExecutionContext context) {
        scheduler.enqueueDue();
        scheduler.expireStaging(stagingRetention);
        kubernetes.purgeExpired();
        raw.expire(Instant.now().minus(Duration.ofDays(Math.max(1, retention))));
    }
}
