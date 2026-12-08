package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionReadRepository;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.CursorPage;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.PageLimits;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.Set;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionFilter;

@Service
public class CollectionQueryService {
    private final CollectionReadRepository repository;

    public CollectionQueryService(CollectionReadRepository repository) {
        this.repository = repository;
    }

    public CursorPage collections(AccessScope scope, UUID cursor, int limit) {
        return collections(scope, CollectionFilter.empty(), cursor, limit);
    }

    public CursorPage collections(AccessScope scope, CollectionFilter filter, UUID cursor, int limit) {
        PageLimits.validate(limit);
        if(filter.environment() != null) scope.requireEnvironment(filter.environment());
        if(filter.search() != null && filter.search().length() > 120) throw new IllegalArgumentException("Search exceeds 120 characters");
        if(filter.provider() != null && filter.provider().length() > 100) throw new IllegalArgumentException("Invalid provider");
        if(filter.lastStatus() != null && !filter.lastStatus().isBlank()
                && !Set.of("PENDING","QUEUED","RUNNING","COMPLETED","PARTIALLY_COMPLETED","FAILED","CANCELLED","NEVER_RUN").contains(filter.lastStatus()))
            throw new IllegalArgumentException("Invalid execution status");
        return CursorPage.fromRows(repository.findCollections(scope, filter, cursor, limit), limit);
    }

    public CursorPage executions(AccessScope scope, UUID cursor, int limit) {
        PageLimits.validate(limit);
        return CursorPage.fromRows(repository.findExecutions(scope, cursor, limit), limit);
    }
}
