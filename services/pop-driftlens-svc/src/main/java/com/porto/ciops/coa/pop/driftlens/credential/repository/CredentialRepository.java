package com.porto.ciops.coa.pop.driftlens.credential.repository;

import com.porto.ciops.coa.pop.driftlens.credential.model.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CredentialRepository {
  private final JdbcClient jdbc;

  public CredentialRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long count() {
    return jdbc.sql("SELECT count(*) FROM pop_driftlens_svc.provider_credential")
        .query(Long.class)
        .single();
  }

  public boolean containsAnotherKey(String keyId) {
    return jdbc.sql(
            "SELECT EXISTS(SELECT 1 FROM pop_driftlens_svc.provider_credential WHERE key_id<>:key)")
        .param("key", keyId)
        .query(Boolean.class)
        .single();
  }

  public StoredCredential find(UUID tenant, UUID id) {
    return jdbc.sql(
            "SELECT id,tenant_id,provider_id,kind,enabled,expires_at,key_id,nonce,ciphertext FROM"
                + " pop_driftlens_svc.provider_credential WHERE tenant_id=:tenant AND id=:id")
        .param("tenant", tenant)
        .param("id", id)
        .query(
            (rs, n) ->
                new StoredCredential(
                    rs.getObject("id", UUID.class),
                    rs.getObject("tenant_id", UUID.class),
                    rs.getString("provider_id"),
                    rs.getString("kind"),
                    rs.getBoolean("enabled"),
                    rs.getTimestamp("expires_at") == null
                        ? null
                        : rs.getTimestamp("expires_at").toInstant(),
                    rs.getString("key_id"),
                    rs.getBytes("nonce"),
                    rs.getBytes("ciphertext")))
        .single();
  }

  public List<Map<String, Object>> list(
      UUID tenant, String provider, String kind, String search, UUID after, int limit) {
    return jdbc.sql(
            "SELECT id,name,provider_id,kind,enabled,expires_at,created_at,updated_at FROM"
                + " pop_driftlens_svc.provider_credential WHERE tenant_id=:tenant AND (:provider=''"
                + " OR provider_id=:provider) AND (:kind='' OR kind=:kind) AND (:search='' OR"
                + " position(lower(:search) in lower(name))>0) AND (:after::uuid IS NULL OR"
                + " id>:after) ORDER BY id LIMIT :limit")
        .param("tenant", tenant)
        .param("provider", provider)
        .param("kind", kind)
        .param("search", search)
        .param("after", after)
        .param("limit", limit)
        .query()
        .listOfRows();
  }

  public UUID save(
      UUID id,
      UUID tenant,
      String provider,
      String kind,
      String name,
      boolean enabled,
      Instant expires,
      EncryptedSecret secret) {
    jdbc.sql(
            "INSERT INTO"
                + " pop_driftlens_svc.provider_credential(id,tenant_id,provider_id,kind,name,enabled,expires_at,key_id,nonce,ciphertext)"
                + " VALUES"
                + " (:id,:tenant,:provider,:kind,:name,:enabled,:expires,:key,:nonce,:ciphertext)"
                + " ON CONFLICT(tenant_id,id) DO UPDATE SET"
                + " name=:name,enabled=:enabled,expires_at=:expires,key_id=:key,nonce=:nonce,ciphertext=:ciphertext,updated_at=now()")
        .param("id", id)
        .param("tenant", tenant)
        .param("provider", provider)
        .param("kind", kind)
        .param("name", name)
        .param("enabled", enabled)
        .param("expires", expires == null ? null : Timestamp.from(expires))
        .param("key", secret.keyId())
        .param("nonce", secret.nonce())
        .param("ciphertext", secret.ciphertext())
        .update();
    return id;
  }

  public List<Map<String, Object>> legacyBindings() {
    return jdbc.sql(
            "SELECT tenant_id,id AS environment_id,provider_id,'API_TOKEN' AS kind,secret_ref,false"
                + " AS platform FROM pop_driftlens_svc.provider_environment WHERE secret_ref ~"
                + " '^(env:|file:)' UNION ALL SELECT"
                + " c.tenant_id,c.environment_id,e.provider_id,'PLATFORM_TOKEN',c.secret_ref,true"
                + " FROM pop_driftlens_svc.kubernetes_connection c JOIN"
                + " pop_driftlens_svc.provider_environment e ON e.id=c.environment_id WHERE"
                + " c.secret_ref ~ '^(env:|file:)'")
        .query()
        .listOfRows();
  }

  public String environmentProvider(UUID tenant, UUID id) {
    return jdbc.sql(
            "SELECT provider_id FROM pop_driftlens_svc.provider_environment WHERE tenant_id=:tenant"
                + " AND id=:id")
        .param("tenant", tenant)
        .param("id", id)
        .query(String.class)
        .single();
  }

  public void bind(UUID tenant, UUID environment, UUID credential, boolean platform) {
    String sql =
        platform
            ? "UPDATE pop_driftlens_svc.kubernetes_connection SET"
                + " secret_ref=:ref,catalog='{}',checked_at=NULL WHERE tenant_id=:tenant AND"
                + " environment_id=:id"
            : "UPDATE pop_driftlens_svc.provider_environment SET secret_ref=:ref WHERE"
                + " tenant_id=:tenant AND id=:id";
    jdbc.sql(sql)
        .param("ref", "db:" + credential)
        .param("tenant", tenant)
        .param("id", environment)
        .update();
  }
}
