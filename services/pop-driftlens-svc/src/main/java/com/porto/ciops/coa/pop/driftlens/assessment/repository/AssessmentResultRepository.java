package com.porto.ciops.coa.pop.driftlens.assessment.repository;

import com.porto.ciops.coa.pop.driftlens.assessment.model.AssessmentChange;
import com.porto.ciops.coa.pop.driftlens.assessment.model.AssessmentOutcome;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class AssessmentResultRepository {
    private final JdbcClient jdbc;

    public AssessmentResultRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public AssessmentChange findChange(UUID tenant, UUID id) {
        return jdbc.sql(
                        "SELECT"
                            + " c.operation,c.technical,e.domain,e.environment_id,coalesce(c.before_context,p.payload)::text"
                            + " AS before,coalesce(c.after_context,n.payload)::text AS after FROM"
                            + " pop_driftlens_svc.entity_change c JOIN pop_driftlens_svc.entity e"
                            + " ON e.id=c.entity_id LEFT JOIN pop_driftlens_svc.entity_version p ON"
                            + " p.id=c.previous_version_id JOIN pop_driftlens_svc.entity_version n"
                            + " ON n.id=c.current_version_id WHERE c.id=:id AND"
                            + " c.tenant_id=:tenant")
                .param("id", id)
                .param("tenant", tenant)
                .query(
                        (rs, n) ->
                                new AssessmentChange(
                                        rs.getString("operation"),
                                        rs.getBoolean("technical"),
                                        rs.getString("domain"),
                                        rs.getObject("environment_id", UUID.class),
                                        rs.getString("before") == null
                                                ? null
                                                : Json.read(rs.getString("before")),
                                        Json.read(rs.getString("after"))))
                .single();
    }

    public List<UUID> findChangesForReprocessing(AccessScope scope, UUID after, int limit) {
        return jdbc.sql(
                        "SELECT c.id FROM pop_driftlens_svc.entity_change c JOIN"
                            + " pop_driftlens_svc.entity e ON e.id=c.entity_id WHERE"
                            + " c.tenant_id=:tenant AND e.environment_id IN (:envs) AND c.id>:after"
                            + " ORDER BY c.id LIMIT :limit")
                .param("tenant", scope.tenantId())
                .param(
                        "envs",
                        scope.environments().isEmpty()
                                ? List.of(new UUID(0, 0))
                                : scope.environments())
                .param("after", after == null ? new UUID(0, 0) : after)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    public void insert(UUID tenant, UUID change, UUID rule, UUID run, AssessmentOutcome result) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.assessment_result(id,tenant_id,change_id,rule_version_id,run_id,classification,criticality,reason)"
                            + " VALUES"
                            + " (:id,:tenant,:change,:rule,:run,:classification,:criticality,:reason)"
                            + " ON CONFLICT ON CONSTRAINT uq_assessment_run DO NOTHING")
                .param("id", UUID.randomUUID())
                .param("tenant", tenant)
                .param("change", change)
                .param("rule", rule)
                .param("run", run)
                .param("classification", result.classification())
                .param("criticality", result.criticality())
                .param("reason", result.reason())
                .update();
    }
}
