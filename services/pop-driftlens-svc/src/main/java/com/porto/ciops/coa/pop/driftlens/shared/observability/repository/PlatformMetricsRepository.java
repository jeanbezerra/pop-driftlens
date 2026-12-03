package com.porto.ciops.coa.pop.driftlens.shared.observability.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PlatformMetricsRepository {
    private final JdbcClient jdbc;

    public PlatformMetricsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long queuedCollections() {
        return jdbc.sql(
                        "SELECT count(*) FROM pop_driftlens_svc.collection_execution WHERE"
                            + " status='QUEUED'")
                .query(Long.class)
                .single();
    }

    public long pendingOutbox() {
        return jdbc.sql(
                        "SELECT count(*) FROM pop_driftlens_svc.outbox_event WHERE processed_at IS"
                            + " NULL")
                .query(Long.class)
                .single();
    }

    public double freshnessSeconds() {
        return jdbc.sql(
                        "SELECT coalesce(extract(epoch FROM now()-min(finished_at)),0)::double"
                            + " precision FROM (SELECT max(finished_at) finished_at FROM"
                            + " pop_driftlens_svc.collection_execution WHERE status='COMPLETED'"
                            + " GROUP BY collection_id) x")
                .query(Double.class)
                .single();
    }
}
