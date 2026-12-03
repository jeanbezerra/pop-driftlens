package com.porto.ciops.coa.pop.driftlens.collection.repository;

import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class CollectionReadRepository {
    private static final UUID START = new UUID(0, 0);
    private final JdbcClient db;

    public CollectionReadRepository(JdbcClient db) {
        this.db = db;
    }

    private List<Map<String, Object>> findCatalog(
            AccessScope a, String kind, UUID cursor, int limit) {

        String sql =
                switch (kind) {
                    case "collections" ->
                            "SELECT"
                                + " c.id,c.environment_id,c.domain,c.config::text,c.interval_seconds,c.enabled"
                                + " FROM pop_driftlens_svc.collection_definition c WHERE"
                                + " c.tenant_id=:tenant AND c.environment_id IN (:envs) AND"
                                + " c.id>:cursor";
                    case "executions" ->
                            "SELECT"
                                + " c.id,d.environment_id,c.collection_id,c.mode,c.status,c.pages,c.processed,c.complete,c.error_code,c.requested_at,c.finished_at"
                                + " FROM pop_driftlens_svc.collection_execution c JOIN"
                                + " pop_driftlens_svc.collection_definition d ON"
                                + " d.id=c.collection_id WHERE c.tenant_id=:tenant AND"
                                + " d.environment_id IN (:envs) AND c.id>:cursor";
                    default -> throw new IllegalArgumentException();
                };
        var q = base(sql + " ORDER BY c.id LIMIT :limit", a, cursor, limit + 1);
        return q.query().listOfRows();
    }

    private List<UUID> environments(AccessScope a) {
        return a.environments().isEmpty() ? List.of(START) : a.environments();
    }

    private JdbcClient.StatementSpec base(String sql, AccessScope a, UUID cursor, int limit) {
        return db.sql(sql)
                .param("tenant", a.tenantId())
                .param("envs", environments(a))
                .param("cursor", cursor == null ? START : cursor)
                .param("limit", limit);
    }

    public List<Map<String, Object>> findCollections(AccessScope scope, UUID cursor, int limit) {
        return findCatalog(scope, "collections", cursor, limit);
    }

    public List<Map<String, Object>> findExecutions(AccessScope scope, UUID cursor, int limit) {
        return findCatalog(scope, "executions", cursor, limit);
    }
}
