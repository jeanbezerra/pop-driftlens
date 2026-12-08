package com.porto.ciops.coa.pop.driftlens.normalization.repository;

import com.porto.ciops.coa.pop.driftlens.normalization.model.NormalizationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class NormalizationPolicyRepository {
    private final JdbcClient jdbc;

    public NormalizationPolicyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<NormalizationPolicy> findCurrent(UUID tenant, DomainType domain) {
        return jdbc.sql(
                        "SELECT"
                            + " version,included_paths::text,excluded_paths::text,timestamp_paths::text,unordered_paths::text"
                            + " FROM pop_driftlens_svc.normalization_policy WHERE tenant_id=:tenant"
                            + " AND domain=:domain ORDER BY created_at DESC,id DESC LIMIT 1")
                .param("tenant", tenant)
                .param("domain", domain.name())
                .query(
                        (rs, n) ->
                                new NormalizationPolicy(
                                        rs.getString(1),
                                        paths(rs.getString(2)),
                                        paths(rs.getString(3)),
                                        paths(rs.getString(4)),
                                        paths(rs.getString(5))))
                .optional();
    }

    public void insert(UUID id, UUID tenant, DomainType domain, NormalizationPolicy policy) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.normalization_policy(id,tenant_id,domain,version,included_paths,excluded_paths,timestamp_paths,unordered_paths)"
                            + " VALUES"
                            + " (:id,:tenant,:domain,:version,:include::jsonb,:exclude::jsonb,:timestamps::jsonb,:unordered::jsonb)")
                .param("id", id)
                .param("tenant", tenant)
                .param("domain", domain.name())
                .param("version", policy.version())
                .param("include", Json.write(policy.included()))
                .param("exclude", Json.write(policy.excluded()))
                .param("timestamps", Json.write(policy.timestampPaths()))
                .param("unordered", Json.write(policy.unorderedPaths()))
                .update();
    }

    public List<Map<String, Object>> findByDomain(UUID tenant, DomainType domain) {
        return jdbc.sql(
                        "SELECT"
                            + " id,domain,version,included_paths::text,excluded_paths::text,timestamp_paths::text,unordered_paths::text,created_at"
                            + " FROM pop_driftlens_svc.normalization_policy WHERE tenant_id=:tenant"
                            + " AND domain=:domain ORDER BY created_at DESC,id DESC LIMIT 100")
                .param("tenant", tenant)
                .param("domain", domain.name())
                .query()
                .listOfRows();
    }

    private Set<String> paths(String json) {
        var result = new HashSet<String>();
        Json.read(json).forEach(n -> result.add(n.asText()));
        return result;
    }
}
