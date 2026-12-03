package com.porto.ciops.coa.pop.driftlens.temporalversioning.repository;

import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.VersionClosure;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.model.CurrentEntityVersion;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.model.EntityVersion;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.*;

@Repository
public class EntityVersionRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    public EntityVersionRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    public Map<UUID, CurrentEntityVersion> findCurrent(List<UUID> entities) {
        Map<UUID, CurrentEntityVersion> result = new HashMap<>();
        jdbc.sql(
                        "SELECT"
                            + " id,entity_id,version,payload::text,content_hash,valid_from,deleted,normalizer_version,schema_version"
                            + " FROM pop_driftlens_svc.entity_version WHERE entity_id IN (:ids) AND"
                            + " valid_to IS NULL")
                .param("ids", entities)
                .query(
                        (rs, n) ->
                                new CurrentEntityVersion(
                                        rs.getObject("id", UUID.class),
                                        rs.getObject("entity_id", UUID.class),
                                        rs.getInt("version"),
                                        Json.read(rs.getString("payload")),
                                        rs.getString("content_hash"),
                                        rs.getTimestamp("valid_from").toInstant(),
                                        rs.getBoolean("deleted"),
                                        rs.getString("normalizer_version"),
                                        rs.getString("schema_version")))
                .list()
                .forEach(v -> result.put(v.entity(), v));
        return result;
    }

    public void close(List<VersionClosure> versions) {
        if (versions.isEmpty()) return;
        batch.batchUpdate(
                "UPDATE pop_driftlens_svc.entity_version SET valid_to=? WHERE id=? AND valid_to IS"
                    + " NULL",
                versions.stream()
                        .map(v -> new Object[] {Timestamp.from(v.validTo()), v.versionId()})
                        .toList());
    }

    public void insert(List<EntityVersion> versions) {
        if (versions.isEmpty()) return;
        batch.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.entity_version(id,tenant_id,entity_id,version,payload,content_hash,valid_from,collected_at,source_modified_at,execution_id,normalizer_version,schema_version,deleted,previous_version_id)"
                    + " VALUES (?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?)",
                versions.stream()
                        .map(
                                v ->
                                        new Object[] {
                                            v.id(),
                                            v.tenant(),
                                            v.entity(),
                                            v.version(),
                                            Json.write(v.payload()),
                                            v.hash(),
                                            Timestamp.from(v.validFrom()),
                                            Timestamp.from(v.collectedAt()),
                                            v.sourceModifiedAt() == null
                                                    ? null
                                                    : Timestamp.from(v.sourceModifiedAt()),
                                            v.execution(),
                                            v.normalizerVersion(),
                                            v.schemaVersion(),
                                            v.deleted(),
                                            v.previousVersion()
                                        })
                        .toList());
    }
}
