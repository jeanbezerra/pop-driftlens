package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.repository.CollectionReadRepository;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.CursorPage;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.PageLimits;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class CollectionQueryService {
    private final CollectionReadRepository repository;

    public CollectionQueryService(CollectionReadRepository repository) {
        this.repository = repository;
    }

    public CursorPage collections(AccessScope scope, UUID cursor, int limit) {
        PageLimits.validate(limit);
        return CursorPage.fromRows(repository.findCollections(scope, cursor, limit), limit);
    }

    public CursorPage executions(AccessScope scope, UUID cursor, int limit) {
        PageLimits.validate(limit);
        return CursorPage.fromRows(repository.findExecutions(scope, cursor, limit), limit);
    }
}
