package com.porto.ciops.coa.pop.driftlens.collection.repository;

import com.porto.ciops.coa.pop.driftlens.collection.model.MissingEntity;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.*;

@Repository
public class ReconciliationRepository {
    private final JdbcClient jdbc;

    public ReconciliationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<MissingEntity> markMissing(ObservationScope scope) {
        // Reconcile the exact collection only after its complete staged snapshot has been promoted.
        return jdbc.sql(
                        "UPDATE pop_driftlens_svc.entity_observation o SET"
                            + " state='MISSING',missing_count=missing_count+1,missing_since=coalesce(missing_since,:at),last_reconciled_at=:at"
                            + " WHERE collection_id=:collection AND state NOT IN"
                            + " ('DELETED','OUT_OF_SCOPE') AND last_seen_at<:at AND"
                            + " (last_reconciled_at IS NULL OR last_reconciled_at<:at) AND NOT"
                            + " EXISTS(SELECT 1 FROM pop_driftlens_svc.collection_staging s JOIN"
                            + " pop_driftlens_svc.entity e ON e.external_id=s.external_id AND"
                            + " e.id=o.entity_id WHERE s.execution_id=:execution) RETURNING"
                            + " entity_id,missing_count")
                .param("at", Timestamp.from(scope.at()))
                .param("collection", scope.collection())
                .param("execution", scope.execution())
                .query(
                        (rs, n) ->
                                new MissingEntity(
                                        rs.getObject("entity_id", UUID.class),
                                        rs.getInt("missing_count")))
                .list();
    }
}
