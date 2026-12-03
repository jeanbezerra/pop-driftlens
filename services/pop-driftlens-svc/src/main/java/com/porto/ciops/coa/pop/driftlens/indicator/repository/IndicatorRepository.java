package com.porto.ciops.coa.pop.driftlens.indicator.repository;

import com.porto.ciops.coa.pop.driftlens.indicator.model.DistributionBucket;
import com.porto.ciops.coa.pop.driftlens.indicator.model.IndicatorCounts;
import com.porto.ciops.coa.pop.driftlens.indicator.model.IndicatorSnapshot;
import com.porto.ciops.coa.pop.driftlens.shared.mapper.SqlRowMapper;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.JsonNode;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
public class IndicatorRepository {
    private final JdbcClient jdbc;

    public IndicatorRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public IndicatorCounts countCoverage(ObservationScope s) {
        return jdbc.sql(
                        """
                        SELECT count(*) AS total,
                          count(*) FILTER(WHERE o.state<>'ACTIVE') AS uncertain,
                          count(*) FILTER(WHERE EXISTS(SELECT 1 FROM pop_driftlens_svc.entity_relationship r JOIN pop_driftlens_svc.entity_relationship_version rv ON rv.relationship_id=r.id WHERE r.source_entity_id=e.id AND r.target_domain='TAG' AND rv.valid_from<=:at AND (rv.valid_to IS NULL OR rv.valid_to>:at))) AS tagged,
                          count(*) FILTER(WHERE EXISTS(SELECT 1 FROM pop_driftlens_svc.entity_relationship r JOIN pop_driftlens_svc.entity_relationship_version rv ON rv.relationship_id=r.id WHERE r.source_entity_id=e.id AND r.target_domain='OWNERSHIP' AND rv.valid_from<=:at AND (rv.valid_to IS NULL OR rv.valid_to>:at))) AS owned
                        FROM pop_driftlens_svc.entity e JOIN pop_driftlens_svc.entity_version v ON v.entity_id=e.id
                        LEFT JOIN pop_driftlens_svc.entity_observation o ON o.entity_id=e.id
                        WHERE e.tenant_id=:tenant AND e.environment_id=:environment AND e.domain=:domain AND NOT v.deleted
                          AND v.valid_from<=:at AND (v.valid_to IS NULL OR v.valid_to>:at)
                        """)
                .param("tenant", s.tenant())
                .param("environment", s.environment())
                .param("domain", s.domain().name())
                .param("at", Timestamp.from(s.at()))
                .query(
                        (rs, n) ->
                                new IndicatorCounts(
                                        rs.getLong("total"),
                                        rs.getLong("uncertain"),
                                        rs.getLong("tagged"),
                                        rs.getLong("owned")))
                .single();
    }

    public boolean isOwnershipCollected(ObservationScope s) {
        return jdbc.sql(
                        "SELECT coalesce((config_snapshot->>'ownershipEnabled')::boolean,false)"
                                + " FROM pop_driftlens_svc.collection_execution WHERE id=:id")
                .param("id", s.execution())
                .query(Boolean.class)
                .single();
    }

    public long countChanges(ObservationScope s, String operation) {
        return jdbc.sql(
                        "SELECT count(*) FROM pop_driftlens_svc.entity_change c JOIN"
                            + " pop_driftlens_svc.entity_version v ON v.id=c.current_version_id"
                            + " WHERE v.execution_id=:execution AND c.operation=:operation AND"
                            + " c.subject_type='ENTITY'")
                .param("execution", s.execution())
                .param("operation", operation)
                .query(Long.class)
                .single();
    }

    public JsonNode config(ObservationScope s) {
        return Json.read(
                jdbc.sql(
                                "SELECT config_snapshot::text FROM"
                                    + " pop_driftlens_svc.collection_execution WHERE id=:id")
                        .param("id", s.execution())
                        .query(String.class)
                        .single());
    }

    public long countRequiredTags(ObservationScope s, JsonNode required) {
        return jdbc.sql(
                        "SELECT count(*) FROM pop_driftlens_svc.entity e JOIN"
                            + " pop_driftlens_svc.entity_version v ON v.entity_id=e.id WHERE"
                            + " e.tenant_id=:tenant AND e.environment_id=:environment AND"
                            + " e.domain=:domain AND NOT v.deleted AND v.valid_from<=:at AND"
                            + " (v.valid_to IS NULL OR v.valid_to>:at) AND NOT EXISTS(SELECT 1 FROM"
                            + " jsonb_array_elements_text(:required::jsonb) required WHERE NOT"
                            + " EXISTS(SELECT 1 FROM pop_driftlens_svc.entity_relationship r JOIN"
                            + " pop_driftlens_svc.entity_relationship_version rv ON"
                            + " rv.relationship_id=r.id WHERE r.source_entity_id=e.id AND"
                            + " r.target_domain='TAG' AND rv.metadata->>'key'=required.value AND"
                            + " rv.valid_from<=:at AND (rv.valid_to IS NULL OR rv.valid_to>:at)))")
                .param("tenant", s.tenant())
                .param("environment", s.environment())
                .param("domain", s.domain().name())
                .param("at", Timestamp.from(s.at()))
                .param("required", Json.write(required))
                .query(Long.class)
                .single();
    }

    public List<DistributionBucket> distribution(ObservationScope s, String indicator) {
        // The expressions come from this fixed catalog; no user-supplied SQL identifiers are
        // accepted.
        String expression =
                switch (indicator) {
                    case "oneagent_versions" -> "v.payload#>>'{properties,agentVersion}'";
                    case "host_monitoring_modes" -> "v.payload#>>'{properties,monitoringMode}'";
                    default -> "v.payload->>'version'";
                };
        return jdbc.sql(
                        "SELECT "
                                + expression
                                + " AS category,count(*) AS count FROM pop_driftlens_svc.entity e"
                                + " JOIN pop_driftlens_svc.entity_version v ON v.entity_id=e.id"
                                + " WHERE e.tenant_id=:tenant AND e.environment_id=:environment AND"
                                + " e.domain=:domain AND NOT v.deleted AND v.valid_from<=:at AND"
                                + " (v.valid_to IS NULL OR v.valid_to>:at) GROUP BY 1 ORDER BY 1")
                .param("tenant", s.tenant())
                .param("environment", s.environment())
                .param("domain", s.domain().name())
                .param("at", Timestamp.from(s.at()))
                .query(
                        (rs, n) ->
                                new DistributionBucket(
                                        rs.getString("category"), rs.getLong("count")))
                .list();
    }

    public long countEnabled(ObservationScope s, boolean enabled) {
        return jdbc.sql(
                        "SELECT count(*) FROM pop_driftlens_svc.entity e JOIN"
                            + " pop_driftlens_svc.entity_version v ON v.entity_id=e.id WHERE"
                            + " e.tenant_id=:tenant AND e.environment_id=:environment AND"
                            + " e.domain=:domain AND NOT v.deleted AND v.valid_from<=:at AND"
                            + " (v.valid_to IS NULL OR v.valid_to>:at) AND"
                            + " v.payload#>'{value,enabled}'=:value::jsonb")
                .param("tenant", s.tenant())
                .param("environment", s.environment())
                .param("domain", s.domain().name())
                .param("at", Timestamp.from(s.at()))
                .param("value", Boolean.toString(enabled))
                .query(Long.class)
                .single();
    }

    public void insert(IndicatorSnapshot snapshot) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.indicator_snapshot(id,tenant_id,environment_id,indicator_id,reference_at,domain,numerator,denominator,value,quality,dimensions)"
                            + " VALUES"
                            + " (:id,:tenant,:environment,:indicator,:at,:domain,:numerator,:denominator,:value,:quality,:dimensions::jsonb)"
                            + " ON CONFLICT(tenant_id,environment_id,indicator_id,domain,reference_at)"
                            + " DO NOTHING")
                .param("id", UUID.randomUUID())
                .param("tenant", snapshot.tenant())
                .param("environment", snapshot.environment())
                .param("indicator", snapshot.indicator())
                .param("at", Timestamp.from(snapshot.at()))
                .param("domain", snapshot.domain())
                .param("numerator", snapshot.numerator())
                .param("denominator", snapshot.denominator())
                .param("value", snapshot.value())
                .param("quality", snapshot.quality())
                .param("dimensions", Json.write(snapshot.dimensions()))
                .update();
    }

    public List<Map<String, Object>> definitions() {
        return jdbc.sql(
                        "SELECT"
                            + " id,name,definition,formula,unit,desired_direction,baseline,threshold"
                            + " FROM pop_driftlens_svc.indicator_definition ORDER BY id")
                .query()
                .listOfRows();
    }

    public List<Map<String, Object>> history(
            AccessScope a,
            String indicator,
            UUID environment,
            Instant from,
            Instant to,
            int limit) {
        var q =
                jdbc.sql(
                                "SELECT"
                                    + " id,environment_id,indicator_id,reference_at,domain,numerator,denominator,value,quality,dimensions::text"
                                    + " FROM pop_driftlens_svc.indicator_snapshot WHERE"
                                    + " tenant_id=:tenant AND environment_id IN (:envs) AND"
                                    + " indicator_id=:indicator AND reference_at>=:from AND"
                                    + " reference_at<:to"
                                        + (environment == null
                                                ? ""
                                                : " AND environment_id=:environment")
                                        + " ORDER BY reference_at,id LIMIT :limit")
                        .param("tenant", a.tenantId())
                        .param(
                                "envs",
                                a.environments().isEmpty()
                                        ? List.of(new UUID(0, 0))
                                        : a.environments())
                        .param("indicator", indicator)
                        .param("from", Timestamp.from(from))
                        .param("to", Timestamp.from(to))
                        .param("limit", limit);
        if (environment != null) q.param("environment", environment);
        return q.query().listOfRows().stream().map(SqlRowMapper::clean).toList();
    }

    public List<Map<String, Object>> scorecards(AccessScope a, Instant at) {
        return jdbc
                .sql(
                        "SELECT DISTINCT ON(environment_id,domain,indicator_id)"
                            + " id,environment_id,indicator_id,domain,reference_at,value,numerator,denominator,quality"
                            + " FROM pop_driftlens_svc.indicator_snapshot WHERE tenant_id=:tenant"
                            + " AND environment_id IN (:envs) AND reference_at<=:at ORDER BY"
                            + " environment_id,domain,indicator_id,reference_at DESC,id DESC LIMIT"
                            + " 500")
                .param("tenant", a.tenantId())
                .param(
                        "envs",
                        a.environments().isEmpty() ? List.of(new UUID(0, 0)) : a.environments())
                .param("at", Timestamp.from(at))
                .query()
                .listOfRows()
                .stream()
                .map(SqlRowMapper::clean)
                .toList();
    }
}
