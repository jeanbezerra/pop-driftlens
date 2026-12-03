package com.porto.ciops.coa.pop.driftlens.inventory.service;

import com.porto.ciops.coa.pop.driftlens.changedetection.service.JsonPatch;
import com.porto.ciops.coa.pop.driftlens.inventory.model.InventoryFilter;
import com.porto.ciops.coa.pop.driftlens.inventory.repository.InventoryReadRepository;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.CursorPage;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.PageLimits;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

@Service
public class InventoryQueryService {
    private final InventoryReadRepository repository;

    public InventoryQueryService(InventoryReadRepository repository) {
        this.repository = repository;
    }

    public CursorPage entities(
            AccessScope a, InventoryFilter f, UUID cursor, int limit, Instant at) {
        validate(a, f, limit);
        return CursorPage.fromRows(repository.entities(a, f, cursor, limit, at), limit);
    }

    public Map<String, Object> entity(AccessScope a, UUID id) {
        return repository.entity(a, id);
    }

    public List<Map<String, Object>> versions(AccessScope a, UUID id, int after, int limit) {
        entity(a, id);
        PageLimits.validate(limit);
        return repository.versions(a, id, after, limit);
    }

    public Map<String, Object> version(AccessScope a, UUID id, int version) {
        entity(a, id);
        return repository.version(a, id, version);
    }

    public Map<String, Object> state(AccessScope a, UUID id, Instant at) {
        entity(a, id);
        return repository.state(a, id, at);
    }

    public CursorPage relationships(AccessScope a, UUID id, Instant at, UUID cursor, int limit) {
        entity(a, id);
        PageLimits.validate(limit);
        return CursorPage.fromRows(repository.relationships(a, id, at, cursor, limit), limit);
    }

    public CursorPage changes(
            AccessScope a, UUID entity, InventoryFilter f, UUID cursor, int limit) {
        validate(a, f, limit);
        if (entity != null) entity(a, entity);
        return CursorPage.fromRows(repository.changes(a, entity, f, cursor, limit), limit);
    }

    public Map<String, Object> change(AccessScope a, UUID id) {
        return repository.change(a, id);
    }

    public CursorPage domainCompare(
            AccessScope a, DomainType domain, Instant from, Instant to, UUID cursor, int limit) {
        PageLimits.validate(limit);
        if (from == null || to == null || from.isAfter(to)) throw new IllegalArgumentException();
        return CursorPage.fromRows(
                repository.domainCompare(a, domain, from, to, cursor, limit), limit);
    }

    private void validate(AccessScope a, InventoryFilter f, int limit) {
        PageLimits.validate(limit);
        if (f.environment() != null) a.requireEnvironment(f.environment());
    }

    public Map<String, Object> compare(
            AccessScope a, UUID id, Integer from, Integer to, Instant fromDate, Instant toDate) {
        boolean byVersion = from != null && to != null && fromDate == null && toDate == null,
                byDate = fromDate != null && toDate != null && from == null && to == null;
        if (!byVersion && !byDate) throw new IllegalArgumentException();
        var before = byVersion ? version(a, id, from) : state(a, id, fromDate);
        var after = byVersion ? version(a, id, to) : state(a, id, toDate);
        return Map.of(
                "entityId",
                id,
                "from",
                before,
                "to",
                after,
                "patch",
                JsonPatch.between(
                        (tools.jackson.databind.JsonNode) before.get("payload"),
                        (tools.jackson.databind.JsonNode) after.get("payload")));
    }
}
