package com.porto.ciops.coa.pop.driftlens.assessment.repository;

import com.porto.ciops.coa.pop.driftlens.assessment.model.AssessmentRuleSeed;
import com.porto.ciops.coa.pop.driftlens.assessment.model.AssessmentRuleVersion;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.JsonNode;

import java.util.*;

@Repository
public class AssessmentRuleRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    public AssessmentRuleRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    public void insert(UUID tenant, UUID id, String name) {
        jdbc.sql(
                        "INSERT INTO pop_driftlens_svc.assessment_rule(id,tenant_id,name) VALUES"
                            + " (:id,:tenant,:name)")
                .param("id", id)
                .param("tenant", tenant)
                .param("name", name)
                .update();
    }

    public void lock(UUID tenant, UUID id) {
        jdbc.sql(
                        "SELECT id FROM pop_driftlens_svc.assessment_rule WHERE tenant_id=:tenant"
                            + " AND id=:id FOR UPDATE")
                .param("tenant", tenant)
                .param("id", id)
                .query(UUID.class)
                .single();
    }

    public void rename(UUID tenant, UUID id, String name) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.assessment_rule SET name=:name WHERE id=:id AND"
                            + " tenant_id=:tenant")
                .param("name", name)
                .param("id", id)
                .param("tenant", tenant)
                .update();
    }

    public void appendVersion(UUID tenant, UUID rule, JsonNode definition) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.assessment_rule_version(id,tenant_id,rule_id,version,definition)"
                            + " SELECT"
                            + " :version,:tenant,:rule,coalesce(max(version),0)+1,:definition::jsonb"
                            + " FROM pop_driftlens_svc.assessment_rule_version WHERE rule_id=:rule")
                .param("version", UUID.randomUUID())
                .param("tenant", tenant)
                .param("rule", rule)
                .param("definition", Json.write(definition))
                .update();
    }

    public List<AssessmentRuleVersion> findCurrent(UUID tenant) {
        return jdbc.sql(
                        "SELECT DISTINCT ON(rule_id) id,definition::text FROM"
                            + " pop_driftlens_svc.assessment_rule_version WHERE tenant_id=:tenant"
                            + " ORDER BY rule_id,version DESC")
                .param("tenant", tenant)
                .query(
                        (rs, n) ->
                                new AssessmentRuleVersion(
                                        rs.getObject("id", UUID.class),
                                        Json.read(rs.getString("definition"))))
                .list();
    }

    public void insertDefaults(List<AssessmentRuleSeed> rules) {
        batch.batchUpdate(
                "INSERT INTO pop_driftlens_svc.assessment_rule(id,tenant_id,name) VALUES (?,?,?) ON"
                        + " CONFLICT(tenant_id,name) DO NOTHING",
                rules.stream()
                        .map(rule -> new Object[] {rule.id(), rule.tenant(), rule.name()})
                        .toList());
        batch.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.assessment_rule_version(id,tenant_id,rule_id,version,definition)"
                    + " VALUES (?,?,?,1,?::jsonb) ON CONFLICT(rule_id,version) DO NOTHING",
                rules.stream()
                        .map(
                                rule ->
                                        new Object[] {
                                            UUID.randomUUID(),
                                            rule.tenant(),
                                            rule.id(),
                                            Json.write(rule.definition())
                                        })
                        .toList());
    }
}
