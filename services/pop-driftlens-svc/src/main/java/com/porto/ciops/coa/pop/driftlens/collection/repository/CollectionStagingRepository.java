package com.porto.ciops.coa.pop.driftlens.collection.repository;

import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderLink;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.*;

@Repository
public class CollectionStagingRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    public CollectionStagingRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    public void upsert(UUID execution, List<ProviderObservation> observations) {
        if (observations.isEmpty()) return;
        batch.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.collection_staging(execution_id,external_id,payload,relationships,schema_version,source_modified_at)"
                    + " VALUES (?,?,?::jsonb,?::jsonb,?,?) ON CONFLICT(execution_id,external_id) DO"
                    + " UPDATE SET"
                    + " payload=excluded.payload,relationships=excluded.relationships,schema_version=excluded.schema_version,source_modified_at=excluded.source_modified_at",
                observations.stream()
                        .map(
                                o ->
                                        new Object[] {
                                            execution,
                                            o.externalId(),
                                            Json.write(o.payload()),
                                            Json.write(o.links()),
                                            o.schemaVersion(),
                                            o.sourceModifiedAt() == null
                                                    ? null
                                                    : Timestamp.from(o.sourceModifiedAt())
                                        })
                        .toList());
    }

    public List<ProviderObservation> lockPending(UUID execution, int limit) {
        return jdbc.sql(
                        "SELECT"
                            + " external_id,payload::text,relationships::text,schema_version,source_modified_at"
                            + " FROM pop_driftlens_svc.collection_staging WHERE execution_id=:id"
                            + " AND NOT processed ORDER BY external_id LIMIT :limit FOR UPDATE")
                .param("id", execution)
                .param("limit", limit)
                .query(
                        (rs, n) -> {
                            var links = new ArrayList<ProviderLink>();
                            Json.read(rs.getString("relationships"))
                                    .forEach(
                                            l ->
                                                    links.add(
                                                            Json.MAPPER.treeToValue(
                                                                    l, ProviderLink.class)));
                            Timestamp source = rs.getTimestamp("source_modified_at");
                            return new ProviderObservation(
                                    rs.getString("external_id"),
                                    Json.read(rs.getString("payload")),
                                    rs.getString("schema_version"),
                                    source == null ? null : source.toInstant(),
                                    links);
                        })
                .list();
    }

    public void markProcessed(UUID execution, List<String> ids) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_staging SET processed=true WHERE"
                                + " execution_id=:execution AND external_id IN (:ids)")
                .param("execution", execution)
                .param("ids", ids)
                .update();
    }

    public long count(UUID execution) {
        return jdbc.sql(
                        "SELECT count(*) FROM pop_driftlens_svc.collection_staging WHERE"
                            + " execution_id=:parent")
                .param("parent", execution)
                .query(Long.class)
                .single();
    }

    public void copy(UUID source, UUID destination) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.collection_staging(execution_id,external_id,payload,relationships,schema_version,source_modified_at)"
                            + " SELECT"
                            + " :id,external_id,payload,relationships,schema_version,source_modified_at"
                            + " FROM pop_driftlens_svc.collection_staging WHERE"
                            + " execution_id=:parent")
                .param("id", destination)
                .param("parent", source)
                .update();
    }

    public void expire(int days) {
        // Bounded retention. Lock execution rows and preserve active/pinned replay sources.
        jdbc.sql(
                        "DELETE FROM pop_driftlens_svc.collection_staging s WHERE"
                            + " (s.execution_id,s.external_id) IN (SELECT"
                            + " s.execution_id,s.external_id FROM"
                            + " pop_driftlens_svc.collection_staging s JOIN"
                            + " pop_driftlens_svc.collection_execution x ON x.id=s.execution_id"
                            + " WHERE x.status IN"
                            + " ('COMPLETED','FAILED','PARTIALLY_COMPLETED','CANCELLED') AND"
                            + " x.finished_at<now()-make_interval(days=>:days) AND"
                            + " (x.replay_protected_until IS NULL OR"
                            + " x.replay_protected_until<now()) AND NOT EXISTS(SELECT 1 FROM"
                            + " pop_driftlens_svc.collection_execution replay WHERE"
                            + " replay.parent_execution_id=x.id AND replay.status IN"
                            + " ('QUEUED','RUNNING','PENDING')) ORDER BY"
                            + " x.finished_at,s.execution_id,s.external_id LIMIT 2000 FOR UPDATE OF"
                            + " x SKIP LOCKED)")
                .param("days", days)
                .update();
    }
}
