package com.porto.ciops.coa.pop.driftlens.collection.repository;

import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.JsonNode;

import java.util.*;

@Repository
public class CollectionDefinitionRepository {
    private final JdbcClient jdbc;

    public CollectionDefinitionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> find(UUID tenant, UUID id) {
        return jdbc.sql(
                        "SELECT id,environment_id,domain,config::text,interval_seconds,enabled FROM"
                            + " pop_driftlens_svc.collection_definition WHERE tenant_id=:tenant AND"
                            + " id=:id")
                .param("tenant", tenant)
                .param("id", id)
                .query()
                .singleRow();
    }

    public String environmentProvider(UUID tenant, UUID environment) {
        return jdbc.sql("SELECT provider_id FROM pop_driftlens_svc.provider_environment WHERE tenant_id=:tenant AND id=:id")
                .param("tenant", tenant).param("id", environment).query(String.class).single();
    }

    public void lock(UUID id) {
        jdbc.sql("SELECT id FROM pop_driftlens_svc.collection_definition WHERE id=:id FOR UPDATE")
                .param("id", id)
                .query(UUID.class)
                .single();
    }

    public void insert(
            UUID id,
            UUID tenant,
            UUID environment,
            DomainType domain,
            JsonNode config,
            int interval,
            boolean enabled) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.collection_definition(id,tenant_id,environment_id,domain,config,interval_seconds,enabled)"
                            + " VALUES"
                            + " (:id,:tenant,:environment,:domain,:config::jsonb,:interval,:enabled)")
                .param("id", id)
                .param("tenant", tenant)
                .param("environment", environment)
                .param("domain", domain.name())
                .param("config", Json.write(config))
                .param("interval", interval)
                .param("enabled", enabled)
                .update();
    }

    public void update(UUID tenant, UUID id, JsonNode config, int interval, boolean enabled) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_definition SET"
                            + " config=:config::jsonb,interval_seconds=:interval,enabled=:enabled"
                            + " WHERE id=:id AND tenant_id=:tenant")
                .param("id", id)
                .param("tenant", tenant)
                .param("config", Json.write(config))
                .param("interval", interval)
                .param("enabled", enabled)
                .update();
    }

    public void markPreviousScopeUnknown(UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.entity_observation SET"
                                + " state='OUT_OF_SCOPE',missing_count=0,missing_since=NULL WHERE"
                                + " collection_id=:id AND state<>'DELETED'")
                .param("id", id)
                .update();
    }

    public List<Map<String, Object>> lockDue() {
        // Only queue scheduling uses SKIP LOCKED; it must not be used to omit inventory rows.
        return jdbc.sql(
                        "SELECT c.id,c.tenant_id,c.config::text FROM"
                            + " pop_driftlens_svc.collection_definition c JOIN"
                            + " pop_driftlens_svc.provider_environment e ON e.id=c.environment_id"
                            + " WHERE c.domain<>'KUBERNETES' AND c.enabled AND e.enabled AND c.next_run_at<=now() AND NOT"
                            + " EXISTS(SELECT 1 FROM pop_driftlens_svc.collection_execution x WHERE"
                            + " x.collection_id=c.id AND x.status IN"
                            + " ('QUEUED','RUNNING','PENDING')) ORDER BY c.next_run_at,c.id LIMIT"
                            + " 100 FOR UPDATE OF c SKIP LOCKED")
                .query()
                .listOfRows();
    }

    public void advanceNextRun(UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_definition SET"
                                + " next_run_at=now()+make_interval(secs=>interval_seconds) WHERE"
                                + " id=:id")
                .param("id", id)
                .update();
    }
}
