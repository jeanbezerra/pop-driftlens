package com.porto.ciops.coa.pop.driftlens.collection.repository;

import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionSubmission;
import com.porto.ciops.coa.pop.driftlens.collection.queue.ExecutionQueue;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcExecutionQueue implements ExecutionQueue {

    private final JdbcClient db;

    public JdbcExecutionQueue(JdbcClient db) {
        this.db = db;
    }

    public void submit(CollectionSubmission request) {
        db.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.collection_execution(id,tenant_id,collection_id,mode,status,parent_execution_id,config_snapshot)"
                            + " VALUES"
                            + " (:id,:tenant,:collection,:mode,'QUEUED',:parent,:config::jsonb)")
                .param("id", request.id())
                .param("tenant", request.tenant())
                .param("collection", request.collection())
                .param("mode", request.mode())
                .param("parent", request.parent())
                .param("config", Json.write(request.config()))
                .update();
    }
}
