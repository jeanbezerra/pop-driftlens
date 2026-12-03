package com.porto.ciops.coa.pop.driftlens.shared.security.repository;

import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.JsonNode;

import java.util.UUID;

@Repository
public class AdministrativeAuditRepository {
    private final JdbcClient jdbc;

    public AdministrativeAuditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(AccessScope scope, String action, UUID resource, JsonNode details) {
        jdbc.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.administrative_audit(id,tenant_id,subject,action,resource_id,details)"
                            + " VALUES (:id,:tenant,:subject,:action,:resource,:details::jsonb)")
                .param("id", UUID.randomUUID())
                .param("tenant", scope.tenantId())
                .param("subject", scope.subject())
                .param("action", action)
                .param("resource", resource.toString())
                .param("details", Json.write(details))
                .update();
    }
}
