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
                        "SELECT e.id,e.provider_id,e.name,e.base_url,e.enabled,c.id AS credential_id,c.name AS credential_name,"
                            + " coalesce(e.enabled AND e.provider_id='DYNATRACE' AND ((k.environment_id IS NULL AND CASE"
                            + " WHEN e.secret_ref LIKE 'db:%' THEN coalesce(c.enabled AND (c.expires_at IS NULL OR c.expires_at>now())"
                            + " AND c.provider_id='DYNATRACE' AND c.kind='API_TOKEN',false) ELSE coalesce(e.secret_ref LIKE 'env:%',false) END)"
                            + " OR (k.environment_id IS NOT NULL AND CASE WHEN jsonb_typeof(k.catalog->'clusters')='array'"
                            + " THEN jsonb_array_length(k.catalog->'clusters')>0 ELSE false END AND"
                            + " CASE WHEN k.secret_ref LIKE 'db:%' THEN coalesce(pc.enabled AND"
                            + " (pc.expires_at IS NULL OR pc.expires_at>now()) AND pc.provider_id='DYNATRACE'"
                            + " AND pc.kind='PLATFORM_TOKEN',false) ELSE true END)),false) AS kubernetes_ready FROM"
                            + " pop_driftlens_svc.provider_environment e LEFT JOIN pop_driftlens_svc.provider_credential c"
                            + " ON c.tenant_id=e.tenant_id AND e.secret_ref=concat('db:',c.id::text)"
                            + " LEFT JOIN pop_driftlens_svc.kubernetes_connection k ON k.tenant_id=e.tenant_id AND k.environment_id=e.id"
                            + " LEFT JOIN pop_driftlens_svc.provider_credential pc ON pc.tenant_id=k.tenant_id AND k.secret_ref=concat('db:',pc.id::text)"
                            + " WHERE e.tenant_id=:tenant AND"
                            + " e.id IN (:ids) ORDER BY e.id LIMIT 500")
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
