package com.porto.ciops.coa.pop.driftlens.collection.repository;

import com.porto.ciops.coa.pop.driftlens.collection.model.RawObjectMetadata;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.UUID;

@Repository
public class CollectionCheckpointRepository {
    private final JdbcClient jdbc;

    public CollectionCheckpointRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID execution, int page, String operation, RawObjectMetadata raw) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.collection_checkpoint(execution_id,page,operation,raw_key,checksum,collected_at)"
                            + " VALUES (:execution,:page,:operation,:key,:checksum,:at)")
                .param("execution", execution)
                .param("page", page)
                .param("operation", operation)
                .param("key", raw.key())
                .param("checksum", raw.checksum())
                .param("at", Timestamp.from(raw.collectedAt()))
                .update();
    }

    public void markProcessed(UUID execution) {
        jdbc.sql(
                        "UPDATE pop_driftlens_svc.collection_checkpoint SET status='PROCESSED'"
                            + " WHERE execution_id=:id")
                .param("id", execution)
                .update();
    }
}
