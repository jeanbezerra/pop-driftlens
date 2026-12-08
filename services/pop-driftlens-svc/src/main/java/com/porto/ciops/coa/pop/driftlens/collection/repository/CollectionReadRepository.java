package com.porto.ciops.coa.pop.driftlens.collection.repository;

import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionFilter;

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
                                + " c.id,d.environment_id,d.domain,c.collection_id,c.mode,c.status,c.pages,c.processed,c.complete,c.error_code,c.requested_at,c.finished_at"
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
        return findCollections(scope, CollectionFilter.empty(), cursor, limit);
    }

    public List<Map<String, Object>> findCollections(AccessScope scope, CollectionFilter filter, UUID cursor, int limit) {
        String sql = """
                SELECT c.id,c.environment_id,c.domain,c.config::text,c.interval_seconds,c.enabled,c.next_run_at,
                       e.name AS environment_name,e.provider_id,e.enabled AS environment_enabled,
                       x.id AS last_execution_id,x.status AS last_status,x.mode AS last_mode,
                       x.requested_at AS last_requested_at,x.started_at AS last_started_at,
                       x.finished_at AS last_finished_at,x.pages AS last_pages,x.processed AS last_processed,
                       x.complete AS last_complete,x.error_code AS last_error_code,
                       EXISTS(SELECT 1 FROM pop_driftlens_svc.collection_execution active
                              WHERE active.collection_id=c.id AND active.status IN ('PENDING','QUEUED','RUNNING')) AS in_flight
                FROM pop_driftlens_svc.collection_definition c
                JOIN pop_driftlens_svc.provider_environment e ON e.id=c.environment_id AND e.tenant_id=c.tenant_id
                LEFT JOIN LATERAL (
                    SELECT run.* FROM pop_driftlens_svc.collection_execution run
                    WHERE run.tenant_id=c.tenant_id AND run.collection_id=c.id
                    ORDER BY run.requested_at DESC,run.id DESC LIMIT 1
                ) x ON true
                WHERE c.tenant_id=:tenant AND c.environment_id IN (:envs) AND c.id>:cursor
                """;
        if (filter.environment() != null) sql += " AND c.environment_id=:environment";
        if (filter.provider() != null && !filter.provider().isBlank()) sql += " AND e.provider_id=:provider";
        if (filter.domain() != null) sql += " AND c.domain=:domain";
        if (filter.enabled() != null) sql += " AND c.enabled=:enabled";
        if (filter.search() != null && !filter.search().isBlank()) sql += " AND position(lower(:search) in lower(concat_ws(' ',e.name,e.provider_id,c.domain,c.id::text)))>0";
        if ("NEVER_RUN".equals(filter.lastStatus())) sql += " AND x.id IS NULL";
        else if (filter.lastStatus() != null && !filter.lastStatus().isBlank()) sql += " AND x.status=:lastStatus";
        var q = base(sql + " ORDER BY c.id LIMIT :limit", scope, cursor, limit + 1);
        if (filter.environment() != null) q.param("environment", filter.environment());
        if (filter.provider() != null && !filter.provider().isBlank()) q.param("provider", filter.provider());
        if (filter.domain() != null) q.param("domain", filter.domain().name());
        if (filter.enabled() != null) q.param("enabled", filter.enabled());
        if (filter.search() != null && !filter.search().isBlank()) q.param("search", filter.search().trim());
        if (filter.lastStatus() != null && !filter.lastStatus().isBlank() && !"NEVER_RUN".equals(filter.lastStatus())) q.param("lastStatus", filter.lastStatus());
        return q.query().listOfRows();
    }

    public List<Map<String, Object>> findExecutions(AccessScope scope, UUID cursor, int limit) {
        return findCatalog(scope, "executions", cursor, limit);
    }
}
