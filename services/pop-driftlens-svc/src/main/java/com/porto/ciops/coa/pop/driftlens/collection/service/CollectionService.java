package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionSubmission;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionConfiguration;
import com.porto.ciops.coa.pop.driftlens.kubernetes.service.KubernetesCollectionService;
import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderCollectionCatalog;
import com.porto.ciops.coa.pop.driftlens.collection.queue.ExecutionQueue;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionDefinitionRepository;
import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionExecutionRepository;
import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;

import java.util.*;

@Service
public class CollectionService {
    private final CollectionDefinitionRepository definitions;
    private final CollectionExecutionRepository executions;
    private final ExecutionQueue queue;
    private final PayloadNormalizer normalizer;
    private final AdministrativeAuditService audit;
    private final ProviderCollectionCatalog capabilities;
    private final KubernetesCollectionService kubernetes;

    public CollectionService(
            CollectionDefinitionRepository definitions,
            CollectionExecutionRepository executions,
            ExecutionQueue queue,
            PayloadNormalizer normalizer,
            AdministrativeAuditService audit, ProviderCollectionCatalog capabilities,
            KubernetesCollectionService kubernetes) {
        this.definitions = definitions;
        this.executions = executions;
        this.queue = queue;
        this.normalizer = normalizer;
        this.audit = audit;
        this.capabilities = capabilities;
        this.kubernetes = kubernetes;
    }

    public Map<String, Object> get(AccessScope scope, UUID id) {
        var row = definitions.find(scope.tenantId(), id);
        scope.requireEnvironment((UUID) row.get("environment_id"));
        return row;
    }

    @Transactional
    public UUID save(
            AccessScope scope,
            UUID id,
            UUID environment,
            DomainType domain,
            JsonNode config,
            int interval,
            boolean enabled) {
        scope.requireEnvironment(environment);
        if (interval < 60
                || interval > 86400
                || !config.isObject()
                || Json.write(config).length() > 32768) throw new IllegalArgumentException();
        if (!normalizer.sanitize(config).equals(config))
            throw new IllegalArgumentException("Secrets are not collection settings");
        capabilities.validate(definitions.environmentProvider(scope.tenantId(), environment), domain, config);
        if (domain == DomainType.KUBERNETES && enabled) kubernetes.validate(scope, environment, config);
        if (id == null) {
            id = UUID.randomUUID();
            definitions.insert(
                    id, scope.tenantId(), environment, domain, config, interval, enabled);
        } else {
            var previous = get(scope, id);
            if (!environment.equals(previous.get("environment_id"))
                    || !domain.name().equals(previous.get("domain")))
                throw new IllegalArgumentException("Collection identity is immutable");
            definitions.lock(id);
            if (executions.hasInFlight(id))
                throw new IllegalArgumentException("Collection is running");
            definitions.update(scope.tenantId(), id, config, interval, enabled);
            if (!Json.read((String) previous.get("config")).equals(config))
                definitions.markPreviousScopeUnknown(id);
        }
        audit.record(scope, "SAVE_COLLECTION", id);
        return id;
    }

    @Transactional
    public UUID enqueue(AccessScope scope, UUID collection, String mode, UUID parent) {
        var definition = get(scope, collection);
        boolean isKubernetes = "KUBERNETES".equals(definition.get("domain"));
        if (isKubernetes && !"FULL_SYNC".equals(mode))
            throw new IllegalArgumentException("Kubernetes supports FULL_SYNC only");
        if (!Set.of("FULL_SYNC", "RECONCILIATION", "REPROCESSING").contains(mode))
            throw new IllegalArgumentException("Unsupported sync mode");
        if (mode.equals("REPROCESSING") && parent == null)
            throw new IllegalArgumentException("Reprocessing requires an execution");
        definitions.lock(collection);
        if (parent != null) executions.lockParent(scope.tenantId(), collection, parent);
        if (parent != null && mode.equals("REPROCESSING")) executions.protectReplaySource(parent);
        var config = Json.read((String) definition.get("config"));
        if (isKubernetes) kubernetes.validate(scope, (UUID) definition.get("environment_id"), config);
        UUID id = UUID.randomUUID();
        queue.submit(
                new CollectionSubmission(
                        id,
                        scope.tenantId(),
                        collection,
                        mode,
                        parent,
                        CollectionConfiguration.snapshot(
                                (String) definition.get("domain"), (UUID) definition.get("environment_id"),
                                config, java.time.Instant.now())));
        audit.record(scope, "ENQUEUE_COLLECTION", id);
        return id;
    }

    public Map<String, Object> execution(AccessScope scope, UUID id) {
        var row = executions.findDetails(scope.tenantId(), id);
        scope.requireEnvironment((UUID) row.get("environment_id"));
        return row;
    }

    @Transactional
    public UUID retry(AccessScope scope, UUID id) {
        var previous = execution(scope, id);
        if (!Set.of("FAILED", "PARTIALLY_COMPLETED", "CANCELLED", "COMPLETED")
                .contains(previous.get("status"))) throw new IllegalArgumentException();
        boolean complete = (Boolean) previous.get("complete");
        if (complete && "REPLAY_SOURCE_EXPIRED".equals(previous.get("error_code")))
            throw new IllegalArgumentException("Expired replay requires a fresh synchronization");
        return enqueue(
                scope,
                (UUID) previous.get("collection_id"),
                complete && !"KUBERNETES".equals(previous.get("domain")) ? "REPROCESSING" : "FULL_SYNC",
                id);
    }

    @Transactional
    public void cancel(AccessScope scope, UUID id) {
        execution(scope, id);
        executions.requestCancellation(scope.tenantId(), id);
        audit.record(scope, "CANCEL_EXECUTION", id);
    }
}
