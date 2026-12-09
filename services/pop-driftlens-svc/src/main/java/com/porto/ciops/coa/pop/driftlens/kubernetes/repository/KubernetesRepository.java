package com.porto.ciops.coa.pop.driftlens.kubernetes.repository;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesScope;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.Snapshot;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes.PlatformConnection;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;

@Repository
public class KubernetesRepository {
  private final JdbcClient jdbc;

  public KubernetesRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void requireDynatrace(UUID tenant, UUID environment) {
    String provider =
        jdbc.sql(
                "SELECT provider_id FROM pop_driftlens_svc.provider_environment WHERE"
                    + " tenant_id=:tenant AND id=:id AND enabled")
            .param("tenant", tenant)
            .param("id", environment)
            .query(String.class)
            .single();
    if (!provider.equals("DYNATRACE"))
      throw new IllegalArgumentException("Kubernetes requires Dynatrace");
  }

  public Optional<PlatformConnection> connection(UUID tenant, UUID environment) {
    return jdbc.sql(
            "SELECT platform_url,secret_ref FROM pop_driftlens_svc.kubernetes_connection WHERE"
                + " tenant_id=:tenant AND environment_id=:env")
        .param("tenant", tenant)
        .param("env", environment)
        .query((rs, n) -> new PlatformConnection(tenant, rs.getString(1), rs.getString(2)))
        .optional();
  }

  public com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext environmentContext(
      UUID tenant, UUID environment) {
    requireDynatrace(tenant, environment);
    return jdbc.sql(
            "SELECT base_url,secret_ref FROM pop_driftlens_svc.provider_environment WHERE"
                + " tenant_id=:tenant AND id=:env AND enabled")
        .param("tenant", tenant)
        .param("env", environment)
        .query(
            (rs, n) ->
                new com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext(
                    tenant, environment, null, rs.getString(1), rs.getString(2), Json.read("{}")))
        .single();
  }

  public Map<String, Object> environmentMetadata(UUID tenant, UUID environment) {
    return jdbc.sql(
            """
            SELECT coalesce(c.id::text,'') AS id,coalesce(c.name,e.name) AS name,
              e.enabled AND CASE WHEN e.secret_ref LIKE 'db:%' THEN
                coalesce(c.enabled AND (c.expires_at IS NULL OR c.expires_at>now())
                  AND c.provider_id='DYNATRACE' AND c.kind='API_TOKEN',false)
                ELSE coalesce(e.secret_ref LIKE 'env:%',false) END AS usable
            FROM pop_driftlens_svc.provider_environment e LEFT JOIN pop_driftlens_svc.provider_credential c
              ON c.tenant_id=e.tenant_id AND e.secret_ref=concat('db:',c.id::text)
            WHERE e.tenant_id=:tenant AND e.id=:env
            """)
        .param("tenant", tenant)
        .param("env", environment)
        .query(
            (rs, n) ->
                Map.<String, Object>of(
                    "credentialId",
                    rs.getString("id"),
                    "credentialName",
                    rs.getString("name"),
                    "credentialUsable",
                    rs.getBoolean("usable")))
        .single();
  }

  public JsonNode catalog(UUID tenant, UUID environment) {
    return jdbc.sql(
            "SELECT catalog::text FROM pop_driftlens_svc.kubernetes_connection WHERE"
                + " tenant_id=:tenant AND environment_id=:env")
        .param("tenant", tenant)
        .param("env", environment)
        .query(String.class)
        .optional()
        .map(Json::read)
        .orElse(Json.read("{}"));
  }

  public Map<String, Object> connectionMetadata(UUID tenant, UUID environment) {
    return jdbc.sql(
            """
            SELECT coalesce(c.id::text,'') AS "credentialId",
                   coalesce(c.name,'') AS "credentialName",
                   CASE WHEN k.secret_ref LIKE 'db:%' THEN
                     coalesce(c.enabled AND (c.expires_at IS NULL OR c.expires_at>now())
                       AND c.provider_id='DYNATRACE' AND c.kind='PLATFORM_TOKEN',false)
                     ELSE true END AS "credentialUsable"
            FROM pop_driftlens_svc.kubernetes_connection k
            LEFT JOIN pop_driftlens_svc.provider_credential c
              ON c.tenant_id=k.tenant_id AND k.secret_ref=concat('db:',c.id::text)
            WHERE k.tenant_id=:tenant AND k.environment_id=:env
            """)
        .param("tenant", tenant)
        .param("env", environment)
        .query(
            (rs, n) ->
                Map.<String, Object>of(
                    "credentialId",
                    rs.getString("credentialId"),
                    "credentialName",
                    rs.getString("credentialName"),
                    "credentialUsable",
                    rs.getBoolean("credentialUsable")))
        .optional()
        .orElse(Map.of("credentialId", "", "credentialName", "", "credentialUsable", false));
  }

  public void saveConnection(UUID tenant, UUID environment, String url, String ref) {
    jdbc.sql(
            "INSERT INTO"
                + " pop_driftlens_svc.kubernetes_connection(tenant_id,environment_id,platform_url,secret_ref)"
                + " VALUES (:tenant,:env,:url,:ref) ON CONFLICT(tenant_id,environment_id) DO UPDATE"
                + " SET platform_url=:url,secret_ref=:ref, catalog=CASE WHEN"
                + " kubernetes_connection.platform_url=:url AND"
                + " kubernetes_connection.secret_ref=:ref THEN kubernetes_connection.catalog ELSE"
                + " '{}'::jsonb END, checked_at=CASE WHEN kubernetes_connection.platform_url=:url"
                + " AND kubernetes_connection.secret_ref=:ref THEN kubernetes_connection.checked_at"
                + " ELSE NULL END")
        .param("tenant", tenant)
        .param("env", environment)
        .param("url", url)
        .param("ref", ref)
        .update();
  }

  public void saveCatalog(
      UUID tenant, UUID environment, PlatformConnection expected, Object catalog) {
    // A concurrent connection edit must not attach discovery from the old credentials.
    jdbc.sql(
            "UPDATE pop_driftlens_svc.kubernetes_connection SET"
                + " catalog=:catalog::jsonb,checked_at=now() WHERE tenant_id=:tenant AND"
                + " environment_id=:env AND platform_url=:url AND secret_ref=:ref")
        .param("tenant", tenant)
        .param("env", environment)
        .param("catalog", Json.write(catalog))
        .param("url", expected.url())
        .param("ref", expected.secretRef())
        .update();
  }

  public boolean heartbeat(UUID tenant, UUID execution) {
    return jdbc.sql(
                "UPDATE pop_driftlens_svc.collection_execution SET heartbeat_at=now() WHERE"
                    + " tenant_id=:tenant AND id=:id AND status='RUNNING' AND NOT cancel_requested")
            .param("tenant", tenant)
            .param("id", execution)
            .update()
        == 1;
  }

  public void finish(UUID tenant, UUID execution, KubernetesScope scope, Snapshot snapshot) {
    boolean complete =
        snapshot.coverage().stream()
            .allMatch(c -> Set.of("COMPLETE", "EMPTY", "SKIPPED").contains(c.status()));
    String encoded = Json.write(snapshot);
    if (encoded.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 11000000)
      throw new com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes
          .PlatformQueryException("SNAPSHOT_SIZE_LIMIT");
    jdbc.sql(
            "INSERT INTO"
                + " pop_driftlens_svc.kubernetes_snapshot(tenant_id,execution_id,environment_id,cluster_uid,scope,snapshot)"
                + " VALUES (:tenant,:id,:env,:cluster,:scope::jsonb,:snapshot::jsonb)")
        .param("tenant", tenant)
        .param("id", execution)
        .param("env", scope.environmentId())
        .param("cluster", scope.clusterUid())
        .param("scope", Json.write(scope))
        .param("snapshot", encoded)
        .update();
    jdbc.sql(
            "UPDATE pop_driftlens_svc.collection_execution SET"
                + " status=:status,complete=:complete,pages=:pages,processed=:processed,finished_at=now(),heartbeat_at=now()"
                + " WHERE tenant_id=:tenant AND id=:id")
        .param("status", complete ? "COMPLETED" : "PARTIALLY_COMPLETED")
        .param("complete", complete)
        .param(
            "pages",
            snapshot.coverage().stream().filter(c -> !c.status().equals("SKIPPED")).count())
        .param(
            "processed",
            snapshot.resources().size() + snapshot.events().size() + snapshot.metrics().size())
        .param("tenant", tenant)
        .param("id", execution)
        .update();
  }

  public JsonNode executionScope(UUID tenant, UUID execution) {
    return Json.read(
        jdbc.sql(
                "SELECT x.config_snapshot::text FROM pop_driftlens_svc.collection_execution x JOIN"
                    + " pop_driftlens_svc.collection_definition c ON c.id=x.collection_id WHERE"
                    + " x.tenant_id=:tenant AND x.id=:id AND c.domain='KUBERNETES'")
            .param("tenant", tenant)
            .param("id", execution)
            .query(String.class)
            .single());
  }

  public JsonNode snapshot(UUID tenant, UUID execution) {
    return Json.read(
        jdbc.sql(
                "SELECT snapshot::text FROM pop_driftlens_svc.kubernetes_snapshot WHERE"
                    + " tenant_id=:tenant AND execution_id=:id")
            .param("tenant", tenant)
            .param("id", execution)
            .query(String.class)
            .single());
  }

  public List<Map<String, Object>> analyses(
      AccessScope scope, UUID environment, UUID cursor, int limit) {
    // Most recent collection first; the cursor retains a deterministic tie-break and tenant scope.
    return jdbc.sql(
            "SELECT x.id,c.environment_id,e.name AS"
                + " environment_name,x.status,x.requested_at,x.finished_at,x.error_code,x.config_snapshot::text"
                + " AS scope, ((s.snapshot->'health') - 'tracks')::text AS health,"
                + " s.snapshot->'health'->>'state' AS health_state FROM"
                + " pop_driftlens_svc.collection_execution x JOIN"
                + " pop_driftlens_svc.collection_definition c ON c.id=x.collection_id JOIN"
                + " pop_driftlens_svc.provider_environment e ON e.id=c.environment_id LEFT JOIN"
                + " pop_driftlens_svc.kubernetes_snapshot s ON s.execution_id=x.id AND"
                + " s.tenant_id=x.tenant_id WHERE x.tenant_id=:tenant AND c.domain='KUBERNETES' AND"
                + " c.environment_id IN (:ids) AND (:env::uuid IS NULL OR c.environment_id=:env)"
                + " AND (:cursor::uuid IS NULL OR (x.requested_at,x.id)< (SELECT requested_at,id"
                + " FROM pop_driftlens_svc.collection_execution WHERE tenant_id=:tenant AND"
                + " id=:cursor)) ORDER BY x.requested_at DESC,x.id DESC LIMIT :limit")
        .param("tenant", scope.tenantId())
        .param(
            "ids", scope.environments().isEmpty() ? List.of(new UUID(0, 0)) : scope.environments())
        .param("env", environment)
        .param("cursor", cursor)
        .param("limit", limit)
        .query()
        .listOfRows();
  }

  public Map<String, Object> entries(
      UUID tenant,
      UUID execution,
      String component,
      String namespace,
      String search,
      String kind,
      String resource,
      int after,
      int limit) {
    if (!Set.of("resources", "events").contains(component)) throw new IllegalArgumentException();
    // Expand only one bounded snapshot after its primary-key lookup. Ordinality is an immutable
    // cursor.
    var rows =
        jdbc.sql(
                "SELECT a.ordinality AS cursor,a.value::text AS value FROM"
                    + " pop_driftlens_svc.kubernetes_snapshot s CROSS JOIN LATERAL"
                    + " jsonb_array_elements(s.snapshot->:component) WITH ORDINALITY"
                    + " a(value,ordinality) WHERE s.tenant_id=:tenant AND s.execution_id=:id AND"
                    + " a.ordinality>:after AND (:ns='' OR a.value->>'namespace'=:ns) AND (:kind=''"
                    + " OR a.value->>'kind'=:kind) AND (:resource='' OR"
                    + " a.value->>'resource'=:resource OR a.value->>'workload'=:resource OR"
                    + " a.value->>'name'=:resource OR a.value->>'node'=:resource OR"
                    + " concat(a.value->>'workloadKind','/',a.value->>'workload')=:resource OR"
                    + " concat(lower(a.value->>'kind'),'/',a.value->>'name')=:resource) AND"
                    + " (:search='' OR position(lower(:search) in lower(a.value::text))>0) ORDER BY"
                    + " a.ordinality LIMIT :limit")
            .param("tenant", tenant)
            .param("id", execution)
            .param("component", component)
            .param("ns", namespace)
            .param("kind", kind)
            .param("resource", resource)
            .param("search", search)
            .param("after", after)
            .param("limit", limit + 1)
            .query()
            .listOfRows();
    var items = new ArrayList<JsonNode>();
    for (var row : rows.stream().limit(limit).toList())
      items.add(Json.read((String) row.get("value")));
    return Map.of(
        "items",
        items,
        "nextCursor",
        rows.size() > limit ? ((Number) rows.get(limit - 1).get("cursor")).intValue() : 0);
  }

  public int purgeExpired(int days) {
    if (days < 1 || days > 3650) throw new IllegalArgumentException();
    // Opt-in retention, at most 100 immutable snapshots per maintenance transaction.
    return jdbc.sql(
            "DELETE FROM pop_driftlens_svc.kubernetes_snapshot WHERE (tenant_id,execution_id) IN"
                + " (SELECT tenant_id,execution_id FROM pop_driftlens_svc.kubernetes_snapshot WHERE"
                + " created_at<now()-make_interval(days=>:days) ORDER BY created_at,execution_id"
                + " LIMIT 100)")
        .param("days", days)
        .update();
  }

  public boolean lockRunnable(UUID tenant, UUID id) {
    return jdbc.sql(
            "SELECT status='RUNNING' AND NOT cancel_requested FROM"
                + " pop_driftlens_svc.collection_execution WHERE tenant_id=:tenant AND id=:id FOR"
                + " UPDATE")
        .param("tenant", tenant)
        .param("id", id)
        .query(Boolean.class)
        .single();
  }
}
