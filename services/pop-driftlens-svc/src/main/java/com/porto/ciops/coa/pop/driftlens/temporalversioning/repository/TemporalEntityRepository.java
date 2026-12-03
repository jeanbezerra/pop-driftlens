package com.porto.ciops.coa.pop.driftlens.temporalversioning.repository;

import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.model.EntityIdentity;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.model.EntityObservationUpdate;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
public class TemporalEntityRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    public TemporalEntityRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    public void insertIdentities(List<EntityIdentity> identities) {
        if (identities.isEmpty()) return;
        batch.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.entity(id,tenant_id,provider_id,environment_id,domain,external_id)"
                    + " VALUES (?,?,?,?,?,?) ON"
                    + " CONFLICT(tenant_id,provider_id,environment_id,domain,external_id) DO"
                    + " NOTHING",
                identities.stream()
                        .map(
                                e ->
                                        new Object[] {
                                            e.id(),
                                            e.tenant(),
                                            e.provider(),
                                            e.environment(),
                                            e.domain().name(),
                                            e.externalId()
                                        })
                        .toList());
    }

    public Map<String, UUID> lockIdentities(ObservationScope scope, List<String> externalIds) {
        // Lock logical identities in UUID order, including identities without a first version.
        var rows =
                jdbc.sql(
                                "SELECT id,external_id FROM pop_driftlens_svc.entity WHERE"
                                    + " tenant_id=:tenant AND provider_id=:provider AND"
                                    + " environment_id=:environment AND domain=:domain AND"
                                    + " external_id IN (:ids) ORDER BY id FOR UPDATE")
                        .param("tenant", scope.tenant())
                        .param("provider", scope.provider())
                        .param("environment", scope.environment())
                        .param("domain", scope.domain().name())
                        .param("ids", externalIds)
                        .query(
                                (rs, n) ->
                                        Map.entry(
                                                rs.getString("external_id"),
                                                rs.getObject("id", UUID.class)))
                        .list();
        Map<String, UUID> result = new HashMap<>();
        rows.forEach(e -> result.put(e.getKey(), e.getValue()));
        return result;
    }

    public Map<UUID, Instant> findLastKnowledge(List<UUID> entities) {
        Map<UUID, Instant> result = new HashMap<>();
        jdbc.sql(
                        "SELECT entity_id,greatest(last_seen_at,last_reconciled_at) FROM"
                                + " pop_driftlens_svc.entity_observation WHERE entity_id IN (:ids)")
                .param("ids", entities)
                .query(
                        (rs, n) ->
                                Map.entry(
                                        rs.getObject(1, UUID.class),
                                        rs.getTimestamp(2).toInstant()))
                .list()
                .forEach(e -> result.put(e.getKey(), e.getValue()));
        return result;
    }

    public void updateObservations(List<EntityObservationUpdate> observations) {
        if (observations.isEmpty()) return;
        batch.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.entity_observation(entity_id,last_seen_at,last_execution_id,collection_id,state)"
                    + " VALUES (?,?,?,?,?) ON CONFLICT(entity_id) DO UPDATE SET"
                    + " last_seen_at=excluded.last_seen_at,last_execution_id=excluded.last_execution_id,collection_id=excluded.collection_id,state=excluded.state,missing_count=0,missing_since=NULL",
                observations.stream()
                        .map(
                                o ->
                                        new Object[] {
                                            o.entity(),
                                            Timestamp.from(o.observedAt()),
                                            o.execution(),
                                            o.collection(),
                                            o.state()
                                        })
                        .toList());
    }
}
