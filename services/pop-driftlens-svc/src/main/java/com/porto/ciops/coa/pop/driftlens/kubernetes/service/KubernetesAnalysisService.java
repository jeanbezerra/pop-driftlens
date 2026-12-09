package com.porto.ciops.coa.pop.driftlens.kubernetes.service;

import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionService;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesScope;
import com.porto.ciops.coa.pop.driftlens.kubernetes.repository.KubernetesRepository;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes.*;
import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.CursorPage;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class KubernetesAnalysisService {
  private final KubernetesRepository repository;
  private final DynatracePlatformClient client;
  private final com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes
          .DynatraceClassicKubernetes
      classic;
  private final DestinationPolicy destinations;
  private final CollectionService collections;
  private final AdministrativeAuditService audit;
  private final com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService credentials;

  public KubernetesAnalysisService(
      KubernetesRepository repository,
      DynatracePlatformClient client,
      DestinationPolicy destinations,
      CollectionService collections,
      AdministrativeAuditService audit,
      com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService credentials,
      com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes.DynatraceClassicKubernetes
          classic) {
    this.repository = repository;
    this.client = client;
    this.destinations = destinations;
    this.collections = collections;
    this.audit = audit;
    this.credentials = credentials;
    this.classic = classic;
  }

  private PlatformConnection connection(AccessScope a, UUID environment) {
    a.requireEnvironment(environment);
    repository.requireDynatrace(a.tenantId(), environment);
    return repository
        .connection(a.tenantId(), environment)
        .orElseThrow(() -> new IllegalArgumentException("Configure the Platform connection first"));
  }

  public Map<String, Object> capabilities(AccessScope a, UUID environment) {
    a.requireEnvironment(environment);
    repository.requireDynatrace(a.tenantId(), environment);
    var c = repository.connection(a.tenantId(), environment);
    if (c.isEmpty()) {
      var metadata = repository.environmentMetadata(a.tenantId(), environment);
      boolean usable = Boolean.TRUE.equals(metadata.get("credentialUsable"));
      var catalog =
          usable
              ? classic.catalog(repository.environmentContext(a.tenantId(), environment))
              : Json.read("{}");
      return Map.of(
          "configured",
          usable,
          "prepared",
          usable,
          "source",
          "CLASSIC",
          "credentialId",
          metadata.get("credentialId"),
          "credentialName",
          metadata.get("credentialName"),
          "platformUrl",
          "",
          "catalog",
          catalog,
          "scanLimitGbytes",
          0,
          "maxQueries",
          40,
          "maxHours",
          24);
    }
    var catalog = repository.catalog(a.tenantId(), environment);
    var metadata = repository.connectionMetadata(a.tenantId(), environment);
    return Map.of(
        "source",
        "PLATFORM",
        "configured",
        c.isPresent(),
        "prepared",
        c.isPresent()
            && Boolean.TRUE.equals(metadata.get("credentialUsable"))
            && catalog.path("clusters").isArray()
            && !catalog.path("clusters").isEmpty(),
        "credentialId",
        metadata.get("credentialId"),
        "credentialName",
        metadata.get("credentialName"),
        "platformUrl",
        c.map(PlatformConnection::url).orElse(""),
        "catalog",
        catalog,
        "scanLimitGbytes",
        client.scanLimitGbytes(),
        "maxQueries",
        8,
        "maxHours",
        24);
  }

  @Transactional
  public void configure(AccessScope a, UUID environment, String url, UUID credentialId) {
    a.requireEnvironment(environment);
    repository.requireDynatrace(a.tenantId(), environment);
    if (url == null || credentialId == null) throw new IllegalArgumentException();
    var uri = destinations.validate(url);
    if (!uri.getHost().matches("[a-zA-Z0-9-]+\\.apps\\.dynatrace\\.com"))
      throw new IllegalArgumentException();
    credentials.require(a.tenantId(), credentialId, "DYNATRACE", "PLATFORM_TOKEN");
    repository.saveConnection(a.tenantId(), environment, uri.toString(), "db:" + credentialId);
    audit.record(a, "KUBERNETES_CONNECTION", environment);
  }

  public JsonNode discover(AccessScope a, UUID environment) {
    a.requireEnvironment(environment);
    repository.requireDynatrace(a.tenantId(), environment);
    if (repository.connection(a.tenantId(), environment).isEmpty())
      return classic.catalog(repository.environmentContext(a.tenantId(), environment));
    var c = connection(a, environment);
    var budget = new PlatformQueryBudget();
    Instant to = Instant.now(), from = to.minus(Duration.ofHours(2));
    var clusters = client.query(c, DynatraceKubernetesQueries.CLUSTERS, from, to, budget, () -> {});
    var choices = new ArrayList<Map<String, String>>();
    for (var n : clusters.records())
      if (n.path("k8s.cluster.uid").asText("").matches("[a-zA-Z0-9._:-]{1,200}"))
        choices.add(
            Map.of(
                "uid",
                n.path("k8s.cluster.uid").asText(),
                "name",
                n.path("k8s.cluster.name").asText(n.path("name").asText("Cluster"))));
    if (choices.size() > 100) choices = new ArrayList<>(choices.subList(0, 100));
    var metricKeys = new TreeSet<String>();
    String metricCode = "";
    try {
      for (var n :
          client.query(c, DynatraceKubernetesQueries.METRICS, from, to, budget, () -> {}).records())
        metricKeys.add(n.path("metric.key").asText(""));
    } catch (PlatformQueryException e) {
      metricCode = e.getMessage();
    }
    boolean events = false;
    String eventCode = "NO_CLUSTER";
    if (!choices.isEmpty())
      try {
        var s =
            new KubernetesScope(
                environment, choices.getFirst().get("uid"), List.of(), from, to, true, false);
        var result =
            client.query(c, DynatraceKubernetesQueries.events(s) + "", from, to, budget, () -> {});
        events = true;
        eventCode = result.records().isEmpty() ? "NO_EVENTS_OBSERVED" : "";
      } catch (PlatformQueryException e) {
        eventCode = e.getMessage();
      }
    var sources = new ArrayList<Map<String, Object>>();
    sources.add(
        Map.of(
            "id",
            "inventory",
            "label",
            "Topologia",
            "available",
            true,
            "code",
            clusters.partial() ? "PARTIAL" : ""));
    sources.add(
        Map.of(
            "id",
            "pods",
            "label",
            "Readiness dos pods",
            "available",
            metricKeys.contains("dt.kubernetes.pods"),
            "code",
            metricCode));
    sources.add(
        Map.of(
            "id",
            "nodes",
            "label",
            "Condições dos nodes",
            "available",
            metricKeys.contains("dt.kubernetes.node.conditions"),
            "code",
            metricCode));
    sources.add(
        Map.of(
            "id", "events", "label", "Eventos Kubernetes", "available", events, "code", eventCode));
    sources.add(
        Map.of(
            "id",
            "stability",
            "label",
            "Reinícios e OOM",
            "available",
            metricKeys.contains("dt.kubernetes.container.restarts")
                || metricKeys.contains("dt.kubernetes.container.oom_kills"),
            "code",
            metricCode));
    var catalog =
        Map.of(
            "checkedAt",
            Instant.now().toString(),
            "clusters",
            choices,
            "clustersTruncated",
            clusters.partial() || clusters.records().size() > 100,
            "metricKeys",
            metricKeys,
            "sources",
            sources);
    repository.saveCatalog(a.tenantId(), environment, c, catalog);
    audit.record(a, "KUBERNETES_DISCOVERY", environment);
    return Json.read(Json.write(catalog));
  }

  public Map<String, Object> namespaces(AccessScope a, UUID environment, String cluster) {
    a.requireEnvironment(environment);
    repository.requireDynatrace(a.tenantId(), environment);
    if (repository.connection(a.tenantId(), environment).isEmpty())
      return classic.namespaces(repository.environmentContext(a.tenantId(), environment), cluster);
    var c = connection(a, environment);
    var result =
        client.query(
            c,
            DynatraceKubernetesQueries.namespaces(cluster),
            Instant.now().minusSeconds(3600),
            Instant.now(),
            new PlatformQueryBudget(),
            () -> {});
    var names = new TreeSet<String>();
    for (var n : result.records())
      if (n.path("name").asText("").matches("[a-z0-9][a-z0-9-]{0,62}"))
        names.add(n.path("name").asText());
    return Map.of(
        "items",
        names.stream().limit(500).toList(),
        "partial",
        result.partial() || names.size() > 500);
  }

  public CursorPage analyses(AccessScope a, UUID environment, UUID cursor, int limit) {
    if (environment != null) a.requireEnvironment(environment);
    if (limit < 1 || limit > 100) throw new IllegalArgumentException();
    var rows =
        repository.analyses(a, environment, cursor, limit + 1).stream()
            .map(
                row -> {
                  var result = new LinkedHashMap<String, Object>(row);
                  result.put("scope", Json.read((String) row.get("scope")));
                  if (row.get("health") != null)
                    result.put("health", Json.read(row.get("health").toString()));
                  return (Map<String, Object>) result;
                })
            .toList();
    return CursorPage.fromRows(rows, limit);
  }

  public Map<String, Object> analysis(AccessScope a, UUID id) {
    var result = new LinkedHashMap<>(collections.execution(a, id));
    result.put("scope", repository.executionScope(a.tenantId(), id));
    try {
      var snapshot = repository.snapshot(a.tenantId(), id);
      result.put("health", snapshot.path("health"));
      result.put("coverage", snapshot.path("coverage"));
      result.put("observedAt", snapshot.path("observedAt"));
      result.put("metrics", snapshot.path("metrics"));
      result.put("events", snapshot.path("events"));
    } catch (org.springframework.dao.EmptyResultDataAccessException pending) {
      if (Set.of("COMPLETED", "PARTIALLY_COMPLETED").contains(result.get("status")))
        result.put("error_code", "SNAPSHOT_EXPIRED");
    }
    return result;
  }

  public JsonNode part(AccessScope a, UUID id, String component) {
    collections.execution(a, id);
    repository.executionScope(a.tenantId(), id);
    if (!Set.of("health", "metrics").contains(component)) throw new IllegalArgumentException();
    return repository.snapshot(a.tenantId(), id).path(component);
  }

  public Map<String, Object> entries(
      AccessScope a,
      UUID id,
      String component,
      String namespace,
      String search,
      String kind,
      String resource,
      int after,
      int limit) {
    collections.execution(a, id);
    if (after < 0
        || limit < 1
        || limit > 100
        || namespace.length() > 63
        || search.length() > 120
        || kind.length() > 50
        || resource.length() > 253) throw new IllegalArgumentException();
    return repository.entries(
        a.tenantId(), id, component, namespace, search, kind, resource, after, limit);
  }

  public void cancel(AccessScope a, UUID id) {
    collections.execution(a, id);
    repository.executionScope(a.tenantId(), id);
    collections.cancel(a, id);
  }
}
