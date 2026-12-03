package com.porto.ciops.coa.pop.driftlens.inventory.repository;

import com.porto.ciops.coa.pop.driftlens.inventory.model.InventoryFilter;
import com.porto.ciops.coa.pop.driftlens.shared.mapper.SqlRowMapper;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
public class InventoryReadRepository {
    private static final UUID START = new UUID(0, 0);
    private final JdbcClient db;

    public InventoryReadRepository(JdbcClient db) {
        this.db = db;
    }

    public List<Map<String, Object>> entities(
            AccessScope a, InventoryFilter f, UUID cursor, int limit, Instant at) {

        Instant time = at == null ? Instant.now() : at;
        String sql =
                """
                SELECT e.id,e.environment_id,e.provider_id,e.domain,e.external_id,v.version,v.payload::text,v.valid_from,v.valid_to,v.deleted,o.state AS current_observation_state,o.last_seen_at AS current_last_seen_at
                FROM pop_driftlens_svc.entity e JOIN pop_driftlens_svc.entity_version v ON v.entity_id=e.id
                LEFT JOIN pop_driftlens_svc.entity_observation o ON o.entity_id=e.id
                WHERE e.tenant_id=:tenant AND e.environment_id IN (:envs) AND e.id>:cursor
                AND v.valid_from<=:at AND (v.valid_to IS NULL OR v.valid_to>:at)
                """
                        + filters(f, "e")
                        + relationshipFilter(f)
                        + (f.criticality() == null
                                ? ""
                                : " AND EXISTS(SELECT 1 FROM pop_driftlens_svc.entity_change c JOIN"
                                      + " pop_driftlens_svc.assessment_result a ON a.change_id=c.id"
                                      + " WHERE c.current_version_id=v.id AND"
                                      + " a.criticality=:criticality)")
                        + " ORDER BY e.id LIMIT :limit";
        var q = base(sql, a, cursor, limit + 1).param("at", Timestamp.from(time));
        bind(q, f);
        return q.query().listOfRows();
    }

    public Map<String, Object> entity(AccessScope a, UUID id) {
        var q =
                db.sql(
                                "SELECT"
                                    + " e.id,e.environment_id,e.provider_id,e.domain,e.external_id,v.version,v.payload::text,v.valid_from,v.valid_to,v.deleted,o.state,o.last_seen_at"
                                    + " FROM pop_driftlens_svc.entity e JOIN"
                                    + " pop_driftlens_svc.entity_version v ON v.entity_id=e.id AND"
                                    + " v.valid_to IS NULL LEFT JOIN"
                                    + " pop_driftlens_svc.entity_observation o ON o.entity_id=e.id"
                                    + " WHERE e.tenant_id=:tenant AND e.environment_id IN (:envs)"
                                    + " AND e.id=:id")
                        .param("tenant", a.tenantId())
                        .param("envs", environments(a))
                        .param("id", id);
        return SqlRowMapper.clean(q.query().singleRow());
    }

    public List<Map<String, Object>> versions(AccessScope a, UUID id, int after, int limit) {

        return db
                .sql(
                        "SELECT"
                            + " id,version,payload::text,content_hash,valid_from,valid_to,collected_at,source_modified_at,execution_id,normalizer_version,schema_version,deleted,previous_version_id"
                            + " FROM pop_driftlens_svc.entity_version WHERE tenant_id=:tenant AND"
                            + " entity_id=:id AND version>:after ORDER BY version LIMIT :limit")
                .param("tenant", a.tenantId())
                .param("id", id)
                .param("after", after)
                .param("limit", limit)
                .query()
                .listOfRows()
                .stream()
                .map(SqlRowMapper::clean)
                .toList();
    }

    public Map<String, Object> version(AccessScope a, UUID id, int version) {
        return SqlRowMapper.clean(
                db.sql(
                                "SELECT"
                                    + " id,version,payload::text,valid_from,valid_to,deleted,normalizer_version,schema_version"
                                    + " FROM pop_driftlens_svc.entity_version WHERE"
                                    + " tenant_id=:tenant AND entity_id=:id AND version=:version")
                        .param("tenant", a.tenantId())
                        .param("id", id)
                        .param("version", version)
                        .query()
                        .singleRow());
    }

    public Map<String, Object> state(AccessScope a, UUID id, Instant at) {
        return SqlRowMapper.clean(
                db.sql(
                                "SELECT id,version,payload::text,valid_from,valid_to,deleted FROM"
                                    + " pop_driftlens_svc.entity_version WHERE tenant_id=:tenant"
                                    + " AND entity_id=:id AND valid_from<=:at AND (valid_to IS NULL"
                                    + " OR valid_to>:at)")
                        .param("tenant", a.tenantId())
                        .param("id", id)
                        .param("at", Timestamp.from(at))
                        .query()
                        .singleRow());
    }

    public List<Map<String, Object>> relationships(
            AccessScope a, UUID id, Instant at, UUID cursor, int limit) {

        return base(
                        "SELECT"
                            + " r.id,r.target_external_id,r.target_domain,r.type,r.origin,v.valid_from,v.valid_to,v.metadata::text"
                            + " FROM pop_driftlens_svc.entity_relationship r JOIN"
                            + " pop_driftlens_svc.entity_relationship_version v ON"
                            + " v.relationship_id=r.id WHERE r.tenant_id=:tenant AND"
                            + " r.source_entity_id=:entity AND r.id>:cursor AND v.valid_from<=:at"
                            + " AND (v.valid_to IS NULL OR v.valid_to>:at) ORDER BY r.id LIMIT"
                            + " :limit",
                        a,
                        cursor,
                        limit + 1)
                .param("entity", id)
                .param("at", Timestamp.from(at == null ? Instant.now() : at))
                .query()
                .listOfRows();
    }

    public List<Map<String, Object>> changes(
            AccessScope a, UUID entity, InventoryFilter f, UUID cursor, int limit) {

        var q =
                base(
                        "SELECT"
                            + " c.id,c.entity_id,e.domain,e.environment_id,c.operation,c.detected_at,c.patch::text,c.technical,c.subject_type,c.previous_version_id,c.current_version_id"
                            + " FROM pop_driftlens_svc.entity_change c JOIN"
                            + " pop_driftlens_svc.entity e ON e.id=c.entity_id WHERE"
                            + " c.tenant_id=:tenant AND e.environment_id IN (:envs) AND"
                            + " c.id>:cursor"
                                + filters(f, "e")
                                + relationshipFilter(f).replace(":at", "c.detected_at")
                                + (entity == null ? "" : " AND c.entity_id=:entity")
                                + (f.from() == null ? "" : " AND c.detected_at>=:from")
                                + (f.to() == null ? "" : " AND c.detected_at<:to")
                                + (f.operation() == null ? "" : " AND c.operation=:operation")
                                + (f.criticality() == null
                                        ? ""
                                        : " AND EXISTS(SELECT 1 FROM"
                                              + " pop_driftlens_svc.assessment_result a WHERE"
                                              + " a.change_id=c.id AND a.criticality=:criticality)")
                                + " ORDER BY c.id LIMIT :limit",
                        a,
                        cursor,
                        limit + 1);
        bind(q, f);
        if (entity != null) q.param("entity", entity);
        return q.query().listOfRows();
    }

    public Map<String, Object> change(AccessScope a, UUID id) {
        return SqlRowMapper.clean(
                db.sql(
                                "SELECT"
                                    + " c.id,c.entity_id,c.operation,c.detected_at,c.patch::text,c.technical,c.subject_type,c.before_context::text"
                                    + " AS before,c.after_context::text AS after FROM"
                                    + " pop_driftlens_svc.entity_change c JOIN"
                                    + " pop_driftlens_svc.entity e ON e.id=c.entity_id WHERE"
                                    + " c.id=:id AND c.tenant_id=:tenant AND e.environment_id IN"
                                    + " (:envs)")
                        .param("id", id)
                        .param("tenant", a.tenantId())
                        .param("envs", environments(a))
                        .query()
                        .singleRow());
    }

    public List<Map<String, Object>> domainCompare(
            AccessScope a, DomainType domain, Instant from, Instant to, UUID cursor, int limit) {

        if (from == null || to == null || from.isAfter(to)) throw new IllegalArgumentException();
        // Two indexed temporal joins preserve created/deleted entities on either side; do not
        // compare only current snapshots.
        return base(
                        "SELECT e.id,e.external_id,a.payload::text AS before,b.payload::text AS"
                            + " after,a.deleted AS before_deleted,b.deleted AS after_deleted FROM"
                            + " pop_driftlens_svc.entity e LEFT JOIN"
                            + " pop_driftlens_svc.entity_version a ON a.entity_id=e.id AND"
                            + " a.valid_from<=:from AND (a.valid_to IS NULL OR a.valid_to>:from)"
                            + " LEFT JOIN pop_driftlens_svc.entity_version b ON b.entity_id=e.id"
                            + " AND b.valid_from<=:to AND (b.valid_to IS NULL OR b.valid_to>:to)"
                            + " WHERE e.tenant_id=:tenant AND e.environment_id IN (:envs) AND"
                            + " e.domain=:domain AND e.id>:cursor AND (a.content_hash IS DISTINCT"
                            + " FROM b.content_hash OR a.deleted IS DISTINCT FROM b.deleted) ORDER"
                            + " BY e.id LIMIT :limit",
                        a,
                        cursor,
                        limit + 1)
                .param("domain", domain.name())
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query()
                .listOfRows();
    }

    private String filters(InventoryFilter f, String alias) {
        return (f.environment() == null ? "" : " AND " + alias + ".environment_id=:environment")
                + (f.provider() == null ? "" : " AND " + alias + ".provider_id=:provider")
                + (f.domain() == null ? "" : " AND " + alias + ".domain=:domain")
                + (f.externalId() == null ? "" : " AND " + alias + ".external_id=:external");
    }

    private String relationshipFilter(InventoryFilter f) {
        return (f.tag() == null
                        ? ""
                        : " AND EXISTS(SELECT 1 FROM pop_driftlens_svc.entity_relationship r JOIN"
                              + " pop_driftlens_svc.entity_relationship_version rv ON"
                              + " rv.relationship_id=r.id WHERE r.source_entity_id=e.id AND"
                              + " r.target_domain='TAG' AND rv.valid_from<=:at AND (rv.valid_to IS"
                              + " NULL OR rv.valid_to>:at) AND rv.metadata->>'key'=:tag)")
                + (f.ownership() == null
                        ? ""
                        : " AND EXISTS(SELECT 1 FROM pop_driftlens_svc.entity_relationship r JOIN"
                              + " pop_driftlens_svc.entity_relationship_version rv ON"
                              + " rv.relationship_id=r.id WHERE r.source_entity_id=e.id AND"
                              + " r.target_domain='OWNERSHIP' AND r.target_external_id=:ownership"
                              + " AND rv.valid_from<=:at AND (rv.valid_to IS NULL OR"
                              + " rv.valid_to>:at))");
    }

    private void bind(JdbcClient.StatementSpec q, InventoryFilter f) {
        if (f.environment() != null) q.param("environment", f.environment());
        if (f.provider() != null) q.param("provider", f.provider());
        if (f.domain() != null) q.param("domain", f.domain().name());
        if (f.externalId() != null) q.param("external", f.externalId());
        if (f.from() != null) q.param("from", Timestamp.from(f.from()));
        if (f.to() != null) q.param("to", Timestamp.from(f.to()));
        if (f.operation() != null) q.param("operation", f.operation());
        if (f.tag() != null) q.param("tag", f.tag());
        if (f.ownership() != null) q.param("ownership", f.ownership());
        if (f.criticality() != null) q.param("criticality", f.criticality());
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
}
