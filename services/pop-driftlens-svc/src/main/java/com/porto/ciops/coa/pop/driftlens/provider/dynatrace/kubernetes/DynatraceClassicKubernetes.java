package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.*;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.DynatraceClient;
import com.porto.ciops.coa.pop.driftlens.provider.exception.ProviderException;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.*;

/** Kubernetes reads using the same Environment API token already bound to the environment. */
@Component
public class DynatraceClassicKubernetes {
  private final DynatraceClient client;
  private final DynatraceKubernetesMapper mapper;

  public DynatraceClassicKubernetes(DynatraceClient client, DynatraceKubernetesMapper mapper) {
    this.client = client;
    this.mapper = mapper;
  }

  private JsonNode clusters(CollectionContext c, Runnable guard) {
    guard.run();
    return client.get(
        c,
        "/api/v2/entities",
        Map.of(
            "entitySelector",
            "type(KUBERNETES_CLUSTER)",
            "fields",
            "+properties",
            "from",
            "now-2h",
            "pageSize",
            "100"));
  }

  private String uid(JsonNode cluster) {
    return cluster
        .path("properties")
        .path("kubernetesClusterId")
        .asText(cluster.path("entityId").asText());
  }

  public JsonNode catalog(CollectionContext c) {
    var response = clusters(c, () -> {});
    var result = Json.MAPPER.createObjectNode();
    var values = result.putArray("clusters");
    for (var cluster : response.path("entities"))
      values.addObject().put("uid", uid(cluster)).put("name", cluster.path("displayName").asText());
    result.put("clustersTruncated", !response.path("nextPageKey").asText("").isBlank());
    result.put("checkedAt", Instant.now().toString());
    result.put("source", "CLASSIC");
    result.putArray("metricKeys");
    var sources = result.putArray("sources");
    sources
        .addObject()
        .put("id", "inventory")
        .put("label", "Inventário Kubernetes")
        .put("available", true)
        .put("code", "ENVIRONMENT_API_TOKEN");
    return result;
  }

  public JsonNode requireCluster(CollectionContext c, String selected, Runnable guard) {
    for (var cluster : clusters(c, guard).path("entities"))
      if (uid(cluster).equals(selected)) return cluster;
    throw new IllegalArgumentException("O cluster selecionado não está disponível neste ambiente");
  }

  private String selector(String type, String relation, String cluster) {
    return "type("
        + type
        + "),toRelationships."
        + relation
        + "(type(KUBERNETES_CLUSTER),entityId(\""
        + cluster
        + "\"))";
  }

  public Map<String, Object> namespaces(CollectionContext c, String clusterUid) {
    var cluster = requireCluster(c, clusterUid, () -> {});
    var gaps = new ArrayList<String>();
    var rows =
        pages(
            c,
            "/api/v2/entities",
            Map.of(
                "entitySelector",
                selector(
                    "CLOUD_APPLICATION_NAMESPACE",
                    "isClusterOfNamespace",
                    cluster.path("entityId").asText()),
                "fields",
                "+properties",
                "from",
                "now-2h",
                "pageSize",
                "500"),
            "entities",
            500,
            () -> {},
            gaps);
    var names = new TreeSet<String>();
    for (var row : rows) {
      String name =
          row.path("properties").path("namespaceName").asText(row.path("displayName").asText());
      if (name.matches("[a-z0-9][a-z0-9-]{0,62}")) names.add(name);
    }
    return Map.of("items", names.stream().toList(), "partial", !gaps.isEmpty());
  }

  private ArrayNode pages(
      CollectionContext c,
      String path,
      Map<String, String> initial,
      String field,
      int limit,
      Runnable guard,
      List<String> gaps) {
    var values = Json.MAPPER.createArrayNode();
    var query = initial;
    var cursors = new HashSet<String>();
    try {
      while (true) {
        guard.run();
        var page = client.get(c, path, query);
        if (!page.path(field).isArray())
          throw new ProviderException("INVALID_CLASSIC_KUBERNETES_RESPONSE");
        if (page.path("warnings").isArray() && !page.path("warnings").isEmpty())
          gaps.add("PROVIDER_WARNING");
        for (var row : page.path(field)) {
          if (values.size() >= limit) {
            gaps.add("RECORD_LIMIT");
            return values;
          }
          values.add(row);
        }
        String cursor = page.path("nextPageKey").asText("");
        if (cursor.isBlank()) return values;
        if (values.size() >= limit || !cursors.add(cursor)) {
          gaps.add("RECORD_LIMIT");
          return values;
        }
        query = Map.of("nextPageKey", cursor);
      }
    } catch (ProviderException unavailable) {
      gaps.add(unavailable.getMessage());
      return values;
    }
  }

  private void coverage(List<Coverage> coverage, String source, int size, List<String> gaps) {
    coverage.add(
        new Coverage(
            source,
            gaps.isEmpty()
                ? (size == 0 ? "EMPTY" : "COMPLETE")
                : (size == 0 ? "UNAVAILABLE" : "PARTIAL"),
            gaps.isEmpty()
                ? "CLASSIC_ENVIRONMENT_API"
                : String.join(",", new LinkedHashSet<>(gaps)),
            size,
            -1));
  }

  private ObjectNode resource(
      JsonNode raw, String type, String clusterUid, Map<String, String> identities) {
    var p = raw.path("properties");
    var n = Json.MAPPER.createObjectNode();
    String id = raw.path("entityId").asText();
    String kind =
        switch (type) {
          case "KUBERNETES_CLUSTER" -> "CLUSTER";
          case "CLOUD_APPLICATION_NAMESPACE" -> "NAMESPACE";
          case "KUBERNETES_NODE" -> "NODE";
          case "CLOUD_APPLICATION_INSTANCE" -> "POD";
          default ->
              p.path("cloudApplicationDeploymentTypes")
                  .path(0)
                  .asText("WORKLOAD")
                  .replace("KUBERNETES_", "");
        };
    n.put("id", id)
        .put("uid", identities.getOrDefault(id, id))
        .put("type", "K8S_" + kind)
        .put("k8s.cluster.uid", clusterUid)
        .put("name", p.path("detectedName").asText(raw.path("displayName").asText()))
        .put("k8s.namespace.name", p.path("namespaceName").asText(""))
        .put("node", p.path("nodeName").asText(""));
    String phase = p.path("cloudApplicationInstancePhase").asText("").toLowerCase(Locale.ROOT);
    if (!phase.isEmpty())
      n.put("phase", phase.substring(0, 1).toUpperCase(Locale.ROOT) + phase.substring(1));
    if (p.path("kubernetesConditions").isArray())
      n.set("conditions", p.path("kubernetesConditions"));
    else if (p.path("currentCondition").isObject())
      n.putArray("conditions").add(p.path("currentCondition"));
    for (var parent : raw.path("fromRelationships").path("isInstanceOf")) {
      String owner = identities.get(parent.path("id").asText());
      if (owner != null) n.putArray("owners").addObject().put("uid", owner).put("controller", true);
    }
    return n;
  }

  public KubernetesEvidence collect(
      CollectionContext c, KubernetesScope scope, Runnable heartbeat) {
    Instant deadline = Instant.now().plusSeconds(180), observed = Instant.now();
    int[] calls = {0};
    Runnable guard =
        () -> {
          heartbeat.run();
          if (++calls[0] > 40 || Instant.now().isAfter(deadline))
            throw new ProviderException("CLASSIC_KUBERNETES_QUERY_LIMIT");
        };
    var cluster = requireCluster(c, scope.clusterUid(), guard);
    String clusterId = cluster.path("entityId").asText();
    var raw = new LinkedHashMap<String, JsonNode>();
    raw.put("KUBERNETES_CLUSTER", Json.MAPPER.createArrayNode().add(cluster));
    var coverage = new ArrayList<Coverage>();
    var inventoryGaps = new ArrayList<String>();
    for (var entry :
        Map.of(
                "CLOUD_APPLICATION_NAMESPACE",
                "isClusterOfNamespace",
                "CLOUD_APPLICATION",
                "isClusterOfCa",
                "KUBERNETES_NODE",
                "isClusterOfNode",
                "CLOUD_APPLICATION_INSTANCE",
                "isClusterOfCai")
            .entrySet()) {
      var gaps =
          entry.getKey().equals("CLOUD_APPLICATION_INSTANCE")
              ? new ArrayList<String>()
              : inventoryGaps;
      var rows =
          pages(
              c,
              "/api/v2/entities",
              Map.of(
                  "entitySelector",
                  selector(entry.getKey(), entry.getValue(), clusterId),
                  "fields",
                  "+properties,+fromRelationships",
                  "from",
                  Long.toString(scope.from().toEpochMilli()),
                  "to",
                  Long.toString(scope.to().toEpochMilli()),
                  "pageSize",
                  "500"),
              "entities",
              5000,
              guard,
              gaps);
      raw.put(entry.getKey(), rows);
      if (entry.getKey().equals("CLOUD_APPLICATION_INSTANCE"))
        coverage(coverage, "podInventory", rows.size(), gaps);
    }
    var identities = new HashMap<String, String>();
    for (var rows : raw.values())
      for (var row : rows) {
        String id = row.path("entityId").asText();
        identities.put(
            id,
            row.path("properties")
                .path("resourceUid")
                .asText(row.path("properties").path("kubernetesNodeUid").asText(id)));
      }
    var records = Json.MAPPER.createArrayNode();
    for (var entry : raw.entrySet())
      for (var row : entry.getValue()) {
        if (records.size() >= 10000) {
          inventoryGaps.add("RECORD_LIMIT");
          break;
        }
        records.add(resource(row, entry.getKey(), scope.clusterUid(), identities));
      }
    coverage(
        coverage,
        "inventory",
        records.size() - raw.get("CLOUD_APPLICATION_INSTANCE").size(),
        inventoryGaps);
    var resources = mapper.resources(records, scope, observed);
    var metrics = new ArrayList<Metric>();
    for (var entry :
        Map.of(
                "pods",
                "pods",
                "nodes",
                "node.conditions",
                "restarts",
                "container.restarts",
                "oom",
                "container.oom_kills")
            .entrySet()) {
      String source = entry.getKey();
      if (!scope.stability() && Set.of("restarts", "oom").contains(source)) {
        coverage.add(new Coverage(source, "SKIPPED", "NOT_SELECTED", 0, 0));
        continue;
      }
      var gaps = new ArrayList<String>();
      int before = metrics.size();
      try {
        String dimensions =
            source.equals("nodes")
                ? "\"k8s.node.name\",\"node_condition\",\"condition_status\""
                : "\"k8s.namespace.name\",\"k8s.workload.name\",\"k8s.workload.kind\"";
        if (source.equals("pods")) dimensions += ",\"pod_condition\",\"pod_phase\"";
        String metric = "builtin:kubernetes." + entry.getValue();
        String expression =
            metric
                + ":filter(eq(\"k8s.cluster.uid\",\""
                + scope.clusterUid()
                + "\")):splitBy("
                + dimensions
                + "):sum";
        guard.run();
        var response =
            client.get(
                c,
                "/api/v2/metrics/query",
                Map.of(
                    "metricSelector",
                    expression,
                    "from",
                    Long.toString(scope.from().toEpochMilli()),
                    "to",
                    Long.toString(scope.to().toEpochMilli()),
                    "resolution",
                    (scope.intervalSeconds() / 60) + "m"));
        if (!response.path("result").isArray())
          throw new ProviderException("INVALID_CLASSIC_METRICS_RESPONSE");
        if (!response.path("nextPageKey").asText("").isBlank()
            || !response.path("warnings").isEmpty()) gaps.add("SOURCE_LIMIT_OR_WARNING");
        for (var result : response.path("result"))
          for (var series : result.path("data")) {
            if (!source.equals("nodes")
                && !scope.namespaces().isEmpty()
                && !scope
                    .namespaces()
                    .contains(series.path("dimensionMap").path("k8s.namespace.name").asText()))
              continue;
            if (metrics.size() - before >= 2000) {
              gaps.add("SERIES_LIMIT");
              break;
            }
            var timestamps = series.path("timestamps");
            if (timestamps.isEmpty()
                || series.path("values").size() != timestamps.size()
                || timestamps.size() > 361) {
              gaps.add("METRIC_CONTRACT_GAPS");
              continue;
            }
            var n = Json.MAPPER.createObjectNode();
            series.path("dimensionMap").properties().forEach(p -> n.set(p.getKey(), p.getValue()));
            long interval =
                timestamps.size() > 1
                    ? timestamps.get(1).asLong() - timestamps.get(0).asLong()
                    : scope.intervalSeconds() * 1000L;
            n.putObject("timeframe")
                .put("start", Instant.ofEpochMilli(timestamps.get(0).asLong()).toString());
            n.put("interval", interval * 1000000L).set("value", series.path("values"));
            metrics.addAll(
                mapper.metrics(
                    Json.MAPPER.createArrayNode().add(n), "dt.kubernetes." + entry.getValue()));
          }
      } catch (ProviderException failure) {
        gaps.add(failure.getMessage());
      }
      coverage(coverage, source, metrics.size() - before, gaps);
    }
    var eventRecords = Json.MAPPER.createArrayNode();
    var eventGaps = new ArrayList<String>();
    if (scope.events()) {
      var seen = new HashSet<String>();
      for (var entry :
          Map.of(
                  "KUBERNETES_CLUSTER",
                  "",
                  "CLOUD_APPLICATION_NAMESPACE",
                  "isClusterOfNamespace",
                  "CLOUD_APPLICATION",
                  "isClusterOfCa",
                  "KUBERNETES_NODE",
                  "isClusterOfNode",
                  "CLOUD_APPLICATION_INSTANCE",
                  "isClusterOfCai")
              .entrySet()) {
        String entities =
            entry.getValue().isBlank()
                ? "type(KUBERNETES_CLUSTER),entityId(\"" + clusterId + "\")"
                : selector(entry.getKey(), entry.getValue(), clusterId);
        var events =
            pages(
                c,
                "/api/v2/events",
                Map.of(
                    "entitySelector",
                    entities,
                    "from",
                    Long.toString(scope.from().toEpochMilli()),
                    "to",
                    Long.toString(scope.to().toEpochMilli()),
                    "pageSize",
                    "1000"),
                "events",
                2000,
                guard,
                eventGaps);
        for (var event : events) {
          if (!seen.add(event.path("eventId").asText())) continue;
          var n = Json.MAPPER.createObjectNode();
          for (var property : event.path("properties"))
            n.put(property.path("key").asText(), property.path("value").asText());
          if (!scope.clusterUid().equals(n.path("k8s.cluster.uid").asText())
              || !n.has("dt.kubernetes.event.uid")) continue;
          if (eventRecords.size() >= 2000) {
            eventGaps.add("EVENT_LIMIT");
            break;
          }
          n.put("event.id", event.path("eventId").asText())
              .put("event.provider", "DYNATRACE_CLASSIC_KUBERNETES")
              .put("timestamp", Instant.ofEpochMilli(event.path("startTime").asLong()).toString());
          for (String key :
              List.of("dt.kubernetes.event.first_seen", "dt.kubernetes.event.last_seen"))
            if (n.has(key)) n.put(key, n.path(key).asText().replace(' ', 'T'));
          try {
            if (n.has("dt.kubernetes.event.count"))
              n.put(
                  "dt.kubernetes.event.count",
                  Long.parseLong(n.path("dt.kubernetes.event.count").asText()));
          } catch (NumberFormatException invalidCount) {
            n.remove("dt.kubernetes.event.count");
          }
          if (!n.has("dt.kubernetes.event.type"))
            n.put("event.type", event.path("eventType").asText());
          eventRecords.add(n);
        }
      }
      coverage(coverage, "events", eventRecords.size(), eventGaps);
    } else coverage.add(new Coverage("events", "SKIPPED", "NOT_SELECTED", 0, 0));
    return new KubernetesEvidence(
        resources,
        mapper.events(eventRecords, scope, resources),
        List.copyOf(metrics),
        List.copyOf(coverage),
        observed);
  }
}
