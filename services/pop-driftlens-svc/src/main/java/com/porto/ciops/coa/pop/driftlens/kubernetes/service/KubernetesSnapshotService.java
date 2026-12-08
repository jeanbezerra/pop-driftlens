package com.porto.ciops.coa.pop.driftlens.kubernetes.service;

import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesScope;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.Snapshot;
import com.porto.ciops.coa.pop.driftlens.kubernetes.repository.KubernetesRepository;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KubernetesSnapshotService {
  private final KubernetesRepository repository;
  private final int retentionDays;

  public KubernetesSnapshotService(
      KubernetesRepository repository,
      @Value("${driftlens.kubernetes.snapshot-retention-days:0}") int retentionDays) {
    if (retentionDays < 0 || retentionDays > 3650)
      throw new IllegalArgumentException("Invalid Kubernetes retention");
    this.repository = repository;
    this.retentionDays = retentionDays;
  }

  @Transactional
  public void purgeExpired() {
    if (retentionDays > 0) repository.purgeExpired(retentionDays);
  }

  @Transactional
  public void save(UUID tenant, UUID execution, KubernetesScope scope, Snapshot snapshot) {
    if (!repository.lockRunnable(tenant, execution)) throw new CollectionCancelledException();
    repository.finish(tenant, execution, scope, snapshot);
  }
}
