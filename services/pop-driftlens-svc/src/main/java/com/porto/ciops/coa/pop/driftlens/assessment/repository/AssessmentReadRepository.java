package com.porto.ciops.coa.pop.driftlens.assessment.repository;

import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class AssessmentReadRepository {
    private static final UUID START = new UUID(0, 0);
    private final JdbcClient db;

    public AssessmentReadRepository(JdbcClient db) {
        this.db = db;
    }

    private List<Map<String, Object>> findCatalog(
            AccessScope a, String kind, UUID cursor, int limit, String classification, UUID rule) {

        String sql =
                switch (kind) {
                    case "assessments" ->
                            "SELECT"
                                + " c.id,c.change_id,c.rule_version_id,c.run_id,c.classification,c.criticality,c.reason,c.assessed_at"
                                + " FROM pop_driftlens_svc.assessment_result c JOIN"
                                + " pop_driftlens_svc.entity_change x ON x.id=c.change_id JOIN"
                                + " pop_driftlens_svc.entity e ON e.id=x.entity_id WHERE"
                                + " c.tenant_id=:tenant AND e.environment_id IN (:envs) AND"
                                + " c.id>:cursor"
                                    + (classification == null
                                            ? ""
                                            : " AND c.classification=:classification");
                    case "rules" ->
                            "SELECT c.id,c.name FROM pop_driftlens_svc.assessment_rule c LEFT JOIN"
                                + " LATERAL(SELECT v.definition FROM"
                                + " pop_driftlens_svc.assessment_rule_version v WHERE"
                                + " v.rule_id=c.id ORDER BY v.version DESC LIMIT 1) latest ON true"
                                + " WHERE c.tenant_id=:tenant AND c.id>:cursor AND"
                                + " (latest.definition->>'environmentId' IS NULL OR"
                                + " (latest.definition->>'environmentId')::uuid IN (:envs))";
                    case "ruleVersions" ->
                            "SELECT c.id,c.version,c.definition::text,c.created_at FROM"
                                + " pop_driftlens_svc.assessment_rule_version c WHERE"
                                + " c.tenant_id=:tenant AND c.rule_id=:rule AND c.id>:cursor AND"
                                + " (c.definition->>'environmentId' IS NULL OR"
                                + " (c.definition->>'environmentId')::uuid IN (:envs))";
                    default -> throw new IllegalArgumentException();
                };
        var q = base(sql + " ORDER BY c.id LIMIT :limit", a, cursor, limit + 1);
        if (classification != null) q.param("classification", classification);
        if (rule != null) q.param("rule", rule);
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

    public List<Map<String, Object>> findAssessments(
            AccessScope scope, UUID cursor, int limit, String classification) {
        return findCatalog(scope, "assessments", cursor, limit, classification, null);
    }

    public List<Map<String, Object>> findRules(AccessScope scope, UUID cursor, int limit) {
        return findCatalog(scope, "rules", cursor, limit, null, null);
    }

    public List<Map<String, Object>> findRuleVersions(
            AccessScope scope, UUID rule, UUID cursor, int limit) {
        return findCatalog(scope, "ruleVersions", cursor, limit, null, rule);
    }
}
