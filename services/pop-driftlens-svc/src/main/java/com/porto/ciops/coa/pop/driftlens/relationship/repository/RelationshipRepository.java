package com.porto.ciops.coa.pop.driftlens.relationship.repository;

import com.porto.ciops.coa.pop.driftlens.relationship.model.CurrentRelationship;
import com.porto.ciops.coa.pop.driftlens.relationship.model.CurrentVersionReference;
import com.porto.ciops.coa.pop.driftlens.relationship.model.RelationshipIdentity;
import com.porto.ciops.coa.pop.driftlens.relationship.model.RelationshipKey;
import com.porto.ciops.coa.pop.driftlens.relationship.model.RelationshipVersion;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.VersionClosure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.*;

@Repository
public class RelationshipRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    public RelationshipRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    public void insertIdentities(List<RelationshipIdentity> identities) {
        if (identities.isEmpty()) return;
        batch.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.entity_relationship(id,tenant_id,source_entity_id,target_external_id,target_domain,type,origin)"
                    + " VALUES (?,?,?,?,?,?,?) ON"
                    + " CONFLICT(source_entity_id,target_external_id,target_domain,type,origin) DO"
                    + " NOTHING",
                identities.stream()
                        .map(
                                i ->
                                        new Object[] {
                                            i.id(),
                                            i.tenant(),
                                            i.source(),
                                            i.target(),
                                            i.domain(),
                                            i.type(),
                                            i.origin()
                                        })
                        .toList());
    }

    public List<CurrentRelationship> findCurrent(List<UUID> sources) {
        // Source entity locks are held by the application transaction. Fetch all relationships in
        // one query.
        return jdbc.sql(
                        "SELECT"
                            + " r.id,r.source_entity_id,r.target_external_id,r.target_domain,r.type,r.origin,v.id"
                            + " AS version_id,v.metadata::text,v.valid_from FROM"
                            + " pop_driftlens_svc.entity_relationship r LEFT JOIN"
                            + " pop_driftlens_svc.entity_relationship_version v ON"
                            + " v.relationship_id=r.id AND v.valid_to IS NULL WHERE"
                            + " r.source_entity_id IN (:ids) ORDER BY r.id")
                .param("ids", sources)
                .query(
                        (rs, n) ->
                                new CurrentRelationship(
                                        rs.getObject("id", UUID.class),
                                        new RelationshipKey(
                                                rs.getObject("source_entity_id", UUID.class),
                                                rs.getString("target_external_id"),
                                                rs.getString("target_domain"),
                                                rs.getString("type"),
                                                rs.getString("origin")),
                                        rs.getObject("version_id", UUID.class),
                                        rs.getString("metadata") == null
                                                ? null
                                                : Json.read(rs.getString("metadata")),
                                        rs.getTimestamp("valid_from") == null
                                                ? null
                                                : rs.getTimestamp("valid_from").toInstant()))
                .list();
    }

    public List<CurrentVersionReference> findCurrentEntityVersions(List<UUID> entities) {
        return jdbc.sql(
                        "SELECT entity_id,id FROM pop_driftlens_svc.entity_version WHERE entity_id"
                            + " IN (:ids) AND valid_to IS NULL")
                .param("ids", entities)
                .query(
                        (rs, n) ->
                                new CurrentVersionReference(
                                        rs.getObject("entity_id", UUID.class),
                                        rs.getObject("id", UUID.class)))
                .list();
    }

    public void closeVersions(List<VersionClosure> versions) {
        if (versions.isEmpty()) return;
        batch.batchUpdate(
                "UPDATE pop_driftlens_svc.entity_relationship_version SET valid_to=? WHERE id=?",
                versions.stream()
                        .map(v -> new Object[] {Timestamp.from(v.validTo()), v.versionId()})
                        .toList());
    }

    public void insertVersions(List<RelationshipVersion> versions) {
        if (versions.isEmpty()) return;
        batch.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.entity_relationship_version(id,relationship_id,valid_from,observed_at,metadata)"
                    + " VALUES (?,?,?,?,?::jsonb)",
                versions.stream()
                        .map(
                                v ->
                                        new Object[] {
                                            v.id(),
                                            v.relationship(),
                                            Timestamp.from(v.validFrom()),
                                            Timestamp.from(v.observedAt()),
                                            Json.write(v.metadata())
                                        })
                        .toList());
    }
}
