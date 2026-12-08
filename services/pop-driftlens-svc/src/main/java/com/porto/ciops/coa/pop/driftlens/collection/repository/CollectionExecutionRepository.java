package com.porto.ciops.coa.pop.driftlens.collection.repository;

import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionExecutionContext;
import com.porto.ciops.coa.pop.driftlens.collection.model.ReplaySource;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
public class CollectionExecutionRepository {
    private final JdbcClient jdbc;

    public CollectionExecutionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean hasInFlight(UUID collection) {
        return jdbc.sql(
                                "SELECT count(*) FROM pop_driftlens_svc.collection_execution WHERE"
                                        + " collection_id=:id AND status IN"
                                        + " ('QUEUED','RUNNING','PENDING')")
                        .param("id", collection)
                        .query(Long.class)
                        .single()
                > 0;
    }

    public void lockParent(UUID tenant, UUID collection, UUID parent) {
        jdbc.sql(
                        "SELECT id FROM pop_driftlens_svc.collection_execution WHERE id=:id AND"
                                + " tenant_id=:tenant AND collection_id=:collection FOR UPDATE")
                .param("id", parent)
                .param("tenant", tenant)
                .param("collection", collection)
                .query(UUID.class)
                .single();
    }

    public void protectReplaySource(UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                                + " replay_protected_until=now()+interval '24 hours' WHERE id=:id")
                .param("id", id)
                .update();
    }

    public Map<String, Object> findDetails(UUID tenant, UUID id) {
        return jdbc.sql(
                        "SELECT"
                            + " x.id,x.collection_id,c.environment_id,c.domain,x.mode,x.status,x.requested_at,x.started_at,x.finished_at,x.pages,x.processed,x.error_code,x.complete,x.parent_execution_id"
                            + " FROM pop_driftlens_svc.collection_execution x JOIN"
                            + " pop_driftlens_svc.collection_definition c ON c.id=x.collection_id"
                            + " WHERE x.tenant_id=:tenant AND x.id=:id")
                .param("tenant", tenant)
                .param("id", id)
                .query()
                .singleRow();
    }

    public void requestCancellation(UUID tenant, UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                            + " cancel_requested=true,status=CASE WHEN status IN"
                            + " ('PENDING','QUEUED') THEN 'CANCELLED' ELSE status END WHERE id=:id"
                            + " AND tenant_id=:tenant AND status IN ('PENDING','QUEUED','RUNNING')")
                .param("id", id)
                .param("tenant", tenant)
                .update();
    }

    public Optional<UUID> claim() {
        // Claim one durable queue row atomically; competing workers may safely skip locked rows.
        return jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                            + " status='RUNNING',started_at=now(),heartbeat_at=now(),observed_at=date_trunc('microseconds',now())"
                            + " WHERE id=(SELECT id FROM pop_driftlens_svc.collection_execution"
                            + " WHERE status='QUEUED' AND NOT cancel_requested ORDER BY"
                            + " requested_at,id FOR UPDATE SKIP LOCKED LIMIT 1) RETURNING id")
                .query(UUID.class)
                .optional();
    }

    public boolean lockRunnable(UUID id) {
        return jdbc.sql(
                        "SELECT NOT cancel_requested AND status='RUNNING' FROM"
                                + " pop_driftlens_svc.collection_execution WHERE id=:id FOR UPDATE")
                .param("id", id)
                .query(Boolean.class)
                .single();
    }

    public boolean canComplete(UUID id) {
        return jdbc.sql(
                        "SELECT complete AND NOT EXISTS(SELECT 1 FROM"
                            + " pop_driftlens_svc.collection_staging s WHERE s.execution_id=x.id"
                            + " AND NOT processed) FROM pop_driftlens_svc.collection_execution x"
                            + " WHERE id=:id")
                .param("id", id)
                .query(Boolean.class)
                .single();
    }

    public void incrementPages(UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                            + " pages=pages+1,heartbeat_at=now() WHERE id=:id")
                .param("id", id)
                .update();
    }

    public void incrementProcessed(UUID id, int count) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                                + " processed=processed+:count,heartbeat_at=now() WHERE id=:id")
                .param("count", count)
                .param("id", id)
                .update();
    }

    public void complete(UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                                + " status='COMPLETED',finished_at=now(),heartbeat_at=now() WHERE"
                                + " id=:id")
                .param("id", id)
                .update();
    }

    public CollectionExecutionContext findContext(UUID id) {
        return jdbc.sql(
                        "SELECT"
                            + " x.tenant_id,x.collection_id,x.mode,x.observed_at,x.config_snapshot::text,x.parent_execution_id,c.domain,c.environment_id,e.provider_id,e.base_url,e.secret_ref,e.enabled"
                            + " FROM pop_driftlens_svc.collection_execution x JOIN"
                            + " pop_driftlens_svc.collection_definition c ON c.id=x.collection_id"
                            + " JOIN pop_driftlens_svc.provider_environment e ON"
                            + " e.id=c.environment_id WHERE x.id=:id")
                .param("id", id)
                .query(
                        (rs, n) ->
                                new CollectionExecutionContext(
                                        rs.getObject("tenant_id", UUID.class),
                                        rs.getObject("collection_id", UUID.class),
                                        rs.getString("mode"),
                                        rs.getTimestamp("observed_at").toInstant(),
                                        Json.read(rs.getString("config_snapshot")),
                                        rs.getObject("parent_execution_id", UUID.class),
                                        DomainType.valueOf(rs.getString("domain")),
                                        rs.getObject("environment_id", UUID.class),
                                        rs.getString("provider_id"),
                                        rs.getString("base_url"),
                                        rs.getString("secret_ref"),
                                        rs.getBoolean("enabled")))
                .single();
    }

    public ReplaySource findReplaySource(UUID tenant, UUID collection, UUID parent) {
        return jdbc.sql(
                        "SELECT observed_at,config_snapshot::text,staged_count FROM"
                            + " pop_driftlens_svc.collection_execution WHERE id=:parent AND"
                            + " tenant_id=:tenant AND collection_id=:collection AND complete")
                .param("parent", parent)
                .param("tenant", tenant)
                .param("collection", collection)
                .query(
                        (rs, n) ->
                                new ReplaySource(
                                        rs.getTimestamp("observed_at").toInstant(),
                                        Json.read(rs.getString("config_snapshot")),
                                        rs.getLong("staged_count")))
                .single();
    }

    public void assignObservationTime(UUID id, Instant at) {
        jdbc.sql("UPDATE pop_driftlens_svc.collection_execution SET observed_at=:at WHERE id=:id")
                .param("at", Timestamp.from(at))
                .param("id", id)
                .update();
    }

    public void markDownloadComplete(UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                            + " complete=true,staged_count=(SELECT count(*) FROM"
                            + " pop_driftlens_svc.collection_staging WHERE"
                            + " execution_id=:id),heartbeat_at=now() WHERE id=:id AND"
                            + " status='RUNNING'")
                .param("id", id)
                .update();
    }

    public void fail(UUID id, boolean cancelled, String code) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET status=CASE WHEN"
                            + " cancel_requested OR :cancelled THEN 'CANCELLED' WHEN processed>0"
                            + " THEN 'PARTIALLY_COMPLETED' ELSE 'FAILED'"
                            + " END,error_code=:code,finished_at=now() WHERE id=:id AND"
                            + " status='RUNNING'")
                .param("cancelled", cancelled)
                .param("code", code)
                .param("id", id)
                .update();
    }

    public void expireLeases() {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET status=CASE WHEN"
                            + " processed>0 THEN 'PARTIALLY_COMPLETED' ELSE 'FAILED'"
                            + " END,error_code='WORKER_LEASE_EXPIRED',finished_at=now() WHERE"
                            + " status='RUNNING' AND heartbeat_at<now()-interval '5 minutes'")
                .update();
    }
}
