package com.porto.ciops.coa.pop.driftlens.identity.repository;

import com.porto.ciops.coa.pop.driftlens.identity.model.IdentityAccess;
import com.porto.ciops.coa.pop.driftlens.identity.model.IdentityUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.*;

@Repository
public class IdentityRepository {
    private static final String USER_COLUMNS =
            "id,tenant_id,username,password_hash,enabled,token_version,failed_attempts,locked_until";
    private final JdbcClient jdbc;

    public IdentityRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    public void lockSetup() {
        jdbc.sql("SELECT pg_advisory_xact_lock(7483661321)").query((rs, n) -> 1).single();
    }

    public boolean hasUsers() {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM pop_driftlens_svc.auth_user)")
                .query(Boolean.class).single();
    }

    public void createTenant(UUID id, String name) {
        jdbc.sql("INSERT INTO pop_driftlens_svc.tenant(id,name) VALUES (:id,:name)")
                .param("id", id).param("name", name).update();
    }

    public void lockTenant(UUID id) {
        jdbc.sql("SELECT id FROM pop_driftlens_svc.tenant WHERE id=:id FOR UPDATE")
                .param("id", id).query(UUID.class).single();
    }

    public UUID createUser(UUID tenant, String username, String hash) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO pop_driftlens_svc.auth_user(id,tenant_id,username,password_hash)"
                + " VALUES (:id,:tenant,:username,:hash)")
                .param("id", id).param("tenant", tenant).param("username", username)
                .param("hash", hash).update();
        return id;
    }

    public Optional<IdentityUser> findForLogin(UUID tenant, String username) {
        return jdbc.sql("SELECT " + USER_COLUMNS + " FROM pop_driftlens_svc.auth_user"
                + " WHERE tenant_id=:tenant AND username=:username FOR UPDATE")
                .param("tenant", tenant).param("username", username)
                .query(IdentityRepository::mapUser).optional();
    }

    public IdentityUser find(UUID tenant, UUID id) {
        return jdbc.sql("SELECT " + USER_COLUMNS + " FROM pop_driftlens_svc.auth_user"
                + " WHERE tenant_id=:tenant AND id=:id")
                .param("tenant", tenant).param("id", id).query(IdentityRepository::mapUser).single();
    }

    public IdentityAccess access(UUID tenant, UUID id) {
        IdentityUser user = find(tenant, id);
        var roles = jdbc.sql("SELECT role_code FROM pop_driftlens_svc.auth_user_role"
                + " WHERE tenant_id=:tenant AND user_id=:id ORDER BY role_code")
                .param("tenant", tenant).param("id", id).query(String.class).list();
        var permissions = jdbc.sql("SELECT DISTINCT p.permission_code"
                + " FROM pop_driftlens_svc.auth_user_role AS r"
                + " JOIN pop_driftlens_svc.auth_role_permission AS p ON p.role_code=r.role_code"
                + " WHERE r.tenant_id=:tenant AND r.user_id=:id ORDER BY p.permission_code")
                .param("tenant", tenant).param("id", id).query(String.class).list();
        List<UUID> environments;
        if (roles.contains("ADMIN")) {
            environments = jdbc.sql("SELECT id FROM pop_driftlens_svc.provider_environment"
                    + " WHERE tenant_id=:tenant ORDER BY id")
                    .param("tenant", tenant).query(UUID.class).list();
        } else {
            environments = jdbc.sql("SELECT environment_id FROM pop_driftlens_svc.auth_user_environment"
                    + " WHERE tenant_id=:tenant AND user_id=:id ORDER BY environment_id")
                    .param("tenant", tenant).param("id", id).query(UUID.class).list();
        }
        return new IdentityAccess(user, roles, permissions, environments);
    }

    public List<UUID> userIds(UUID tenant) {
        return jdbc.sql("SELECT id FROM pop_driftlens_svc.auth_user WHERE tenant_id=:tenant"
                + " ORDER BY username LIMIT 200").param("tenant", tenant).query(UUID.class).list();
    }

    public List<Map<String,Object>> rolePermissions() {
        return jdbc.sql("SELECT r.code,r.description,p.permission_code"
                + " FROM pop_driftlens_svc.auth_role AS r"
                + " JOIN pop_driftlens_svc.auth_role_permission AS p ON p.role_code=r.code"
                + " ORDER BY r.code,p.permission_code").query().listOfRows();
    }

    public boolean validGrants(UUID tenant, Set<String> roles, Set<UUID> environments) {
        if (roles.isEmpty() || roles.size() > 3 || environments.size() > 200) return false;
        long roleCount = jdbc.sql("SELECT count(*) FROM pop_driftlens_svc.auth_role WHERE code IN (:roles)")
                .param("roles", roles).query(Long.class).single();
        if (roleCount != roles.size()) return false;
        return environments.isEmpty() || jdbc.sql("SELECT count(*) FROM pop_driftlens_svc.provider_environment"
                + " WHERE tenant_id=:tenant AND id IN (:ids)")
                .param("tenant", tenant).param("ids", environments).query(Long.class).single() == environments.size();
    }

    public void replaceGrants(UUID tenant, UUID id, Set<String> roles, Set<UUID> environments) {
        jdbc.sql("DELETE FROM pop_driftlens_svc.auth_user_role WHERE tenant_id=:tenant AND user_id=:id")
                .param("tenant", tenant).param("id", id).update();
        jdbc.sql("DELETE FROM pop_driftlens_svc.auth_user_environment WHERE tenant_id=:tenant AND user_id=:id")
                .param("tenant", tenant).param("id", id).update();
        for (String role : roles) {
            jdbc.sql("INSERT INTO pop_driftlens_svc.auth_user_role(tenant_id,user_id,role_code)"
                    + " VALUES (:tenant,:id,:role)").param("tenant", tenant).param("id", id)
                    .param("role", role).update();
        }
        for (UUID environment : environments) {
            jdbc.sql("INSERT INTO pop_driftlens_svc.auth_user_environment(tenant_id,user_id,environment_id)"
                    + " VALUES (:tenant,:id,:environment)").param("tenant", tenant).param("id", id)
                    .param("environment", environment).update();
        }
    }

    public long otherEnabledAdmins(UUID tenant, UUID excluded) {
        return jdbc.sql("SELECT count(*) FROM pop_driftlens_svc.auth_user AS u"
                + " JOIN pop_driftlens_svc.auth_user_role AS r ON r.tenant_id=u.tenant_id AND r.user_id=u.id"
                + " WHERE u.tenant_id=:tenant AND u.id<>:id AND u.enabled AND r.role_code='ADMIN'")
                .param("tenant", tenant).param("id", excluded).query(Long.class).single();
    }

    public void failedLogin(UUID tenant, UUID id) {
        jdbc.sql("UPDATE pop_driftlens_svc.auth_user SET failed_attempts=failed_attempts+1,"
                + " locked_until=CASE WHEN failed_attempts+1>=5 THEN now()+interval '15 minutes' ELSE NULL END"
                + " WHERE tenant_id=:tenant AND id=:id").param("tenant", tenant).param("id", id).update();
    }

    public void successfulLogin(UUID tenant, UUID id) {
        jdbc.sql("UPDATE pop_driftlens_svc.auth_user SET failed_attempts=0,locked_until=NULL"
                + " WHERE tenant_id=:tenant AND id=:id").param("tenant", tenant).param("id", id).update();
    }

    public void updateEnabled(UUID tenant, UUID id, boolean enabled) {
        jdbc.sql("UPDATE pop_driftlens_svc.auth_user SET enabled=:enabled,token_version=token_version+1"
                + " WHERE tenant_id=:tenant AND id=:id").param("enabled", enabled)
                .param("tenant", tenant).param("id", id).update();
    }

    public void revokeTokens(UUID tenant, UUID id) {
        jdbc.sql("UPDATE pop_driftlens_svc.auth_user SET token_version=token_version+1"
                + " WHERE tenant_id=:tenant AND id=:id").param("tenant", tenant).param("id", id).update();
    }

    public void changePassword(UUID tenant, UUID id, String hash) {
        jdbc.sql("UPDATE pop_driftlens_svc.auth_user SET password_hash=:hash,token_version=token_version+1,"
                + "failed_attempts=0,locked_until=NULL WHERE tenant_id=:tenant AND id=:id")
                .param("hash", hash).param("tenant", tenant).param("id", id).update();
    }

    private static IdentityUser mapUser(ResultSet rs, int row) throws SQLException {
        OffsetDateTime locked = rs.getObject("locked_until", OffsetDateTime.class);
        return new IdentityUser(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getString("username"), rs.getString("password_hash"), rs.getBoolean("enabled"),
                rs.getLong("token_version"), rs.getInt("failed_attempts"), locked == null ? null : locked.toInstant());
    }
}
