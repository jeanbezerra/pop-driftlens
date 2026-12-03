package com.porto.ciops.coa.pop.driftlens.provider.repository;

import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class EnvironmentRepository {
    private final JdbcClient jdbc;

    public EnvironmentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insertTenantIfAbsent(UUID tenant, String name) {
        jdbc.sql(
                        "INSERT INTO pop_driftlens_svc.tenant(id,name) VALUES (:id,:name) ON"
                            + " CONFLICT(id) DO NOTHING")
                .param("id", tenant)
                .param("name", name)
                .update();
    }

    public void insert(UUID id, UUID tenant, String name, String url, String reference) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.provider_environment(id,tenant_id,provider_id,name,base_url,secret_ref)"
                            + " VALUES (:id,:tenant,'DYNATRACE',:name,:url,:ref)")
                .param("id", id)
                .param("tenant", tenant)
                .param("name", name)
                .param("url", url)
                .param("ref", reference)
                .update();
    }

    public List<Map<String, Object>> findAuthorized(AccessScope scope) {
        return jdbc.sql(
                        "SELECT id,provider_id,name,base_url,enabled FROM"
                            + " pop_driftlens_svc.provider_environment WHERE tenant_id=:tenant AND"
                            + " id IN (:ids) ORDER BY id LIMIT 500")
                .param("tenant", scope.tenantId())
                .param(
                        "ids",
                        scope.environments().isEmpty()
                                ? List.of(new UUID(0, 0))
                                : scope.environments())
                .query()
                .listOfRows();
    }

    public List<Map<String, Object>> findProviders() {
        return jdbc.sql("SELECT id,name FROM pop_driftlens_svc.provider ORDER BY id")
                .query()
                .listOfRows();
    }
}
