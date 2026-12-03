package com.porto.ciops.coa.pop.driftlens.outbox.repository;

import com.porto.ciops.coa.pop.driftlens.outbox.model.OutboxEvent;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class OutboxRepository {
    private final JdbcTemplate batch;
    private final JdbcClient jdbc;

    public OutboxRepository(JdbcTemplate batch, JdbcClient jdbc) {
        this.batch = batch;
        this.jdbc = jdbc;
    }

    public void insert(List<OutboxEvent> events) {
        if (events.isEmpty()) return;
        batch.batchUpdate(
                "INSERT INTO pop_driftlens_svc.outbox_event(id,tenant_id,type,aggregate_id,payload)"
                    + " VALUES (?,?,?,?,?::jsonb)",
                events.stream()
                        .map(
                                e ->
                                        new Object[] {
                                            e.id(),
                                            e.tenant(),
                                            e.type(),
                                            e.aggregate(),
                                            Json.write(e.payload())
                                        })
                        .toList());
    }

    public Optional<OutboxEvent> lockNext() {
        // Competing consumers skip only locked queue entries; event processing stays in the caller
        // transaction.
        return jdbc.sql(
                        "SELECT id,tenant_id,type,aggregate_id,payload::text FROM"
                            + " pop_driftlens_svc.outbox_event WHERE processed_at IS NULL AND"
                            + " available_at<=now() AND attempts<10 ORDER BY available_at,id LIMIT"
                            + " 1 FOR UPDATE SKIP LOCKED")
                .query(
                        (rs, n) ->
                                new OutboxEvent(
                                        rs.getObject("id", UUID.class),
                                        rs.getObject("tenant_id", UUID.class),
                                        rs.getString("type"),
                                        rs.getObject("aggregate_id", UUID.class),
                                        Json.read(rs.getString("payload"))))
                .optional();
    }

    public void markProcessed(UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.outbox_event SET"
                            + " processed_at=now(),attempts=attempts+1 WHERE id=:id")
                .param("id", id)
                .update();
    }

    public void postpone(UUID id) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.outbox_event SET"
                            + " attempts=attempts+1,available_at=now()+make_interval(secs=>least(3600,30*power(2,attempts)::integer))"
                            + " WHERE id=:id AND processed_at IS NULL")
                .param("id", id)
                .update();
    }
}
