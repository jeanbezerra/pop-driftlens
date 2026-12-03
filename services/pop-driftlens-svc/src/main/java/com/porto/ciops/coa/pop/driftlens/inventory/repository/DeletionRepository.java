package com.porto.ciops.coa.pop.driftlens.inventory.repository;

import com.porto.ciops.coa.pop.driftlens.inventory.model.CurrentDeletionState;
import com.porto.ciops.coa.pop.driftlens.inventory.model.DeletionObservation;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
public class DeletionRepository {
    private final JdbcClient jdbc;

    public DeletionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public DeletionObservation lockObservation(UUID entity) {
        return jdbc.sql(
                        "SELECT o.collection_id,o.missing_count,o.missing_since,c.config::text FROM"
                            + " pop_driftlens_svc.entity_observation o JOIN"
                            + " pop_driftlens_svc.collection_definition c ON c.id=o.collection_id"
                            + " WHERE o.entity_id=:id FOR UPDATE OF c,o")
                .param("id", entity)
                .query(
                        (rs, n) ->
                                new DeletionObservation(
                                        rs.getObject("collection_id", UUID.class),
                                        rs.getInt("missing_count"),
                                        rs.getTimestamp("missing_since") == null
                                                ? null
                                                : rs.getTimestamp("missing_since").toInstant(),
                                        Json.read(rs.getString("config"))))
                .single();
    }

    public void insertConfirmationExecution(
            UUID execution, UUID tenant, UUID collection, Instant at, String config) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.collection_execution(id,tenant_id,collection_id,mode,status,observed_at,started_at,finished_at,config_snapshot)"
                            + " VALUES"
                            + " (:id,:tenant,:collection,'RECONCILIATION','COMPLETED',:at,now(),now(),:config::jsonb)")
                .param("id", execution)
                .param("tenant", tenant)
                .param("collection", collection)
                .param("at", Timestamp.from(at))
                .param("config", config)
                .update();
    }

    public CurrentDeletionState findCurrent(UUID entity) {
        return jdbc.sql(
                        "SELECT payload::text,schema_version FROM pop_driftlens_svc.entity_version"
                            + " WHERE entity_id=:id AND valid_to IS NULL")
                .param("id", entity)
                .query(
                        (rs, n) ->
                                new CurrentDeletionState(
                                        Json.read(rs.getString("payload")),
                                        rs.getString("schema_version")))
                .single();
    }
}
