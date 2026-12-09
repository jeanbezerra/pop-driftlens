package com.porto.ciops.coa.pop.driftlens.kubernetes.service;

import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionExecutionContext;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.*;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesScope;
import com.porto.ciops.coa.pop.driftlens.kubernetes.repository.KubernetesRepository;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes.*;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

@Service
public class KubernetesAnalysisRunner {
  private final KubernetesRepository repository;
  private final DynatracePlatformClient client;
  private final DynatraceKubernetesMapper mapper;
  private final KubernetesHealthEvaluator evaluator;
  private final KubernetesSnapshotService snapshots;
  private final DynatraceClassicKubernetes classic;

  public KubernetesAnalysisRunner(
      KubernetesRepository repository,
      DynatracePlatformClient client,
      DynatraceKubernetesMapper mapper,
      KubernetesHealthEvaluator evaluator,
      KubernetesSnapshotService snapshots,
      DynatraceClassicKubernetes classic) {
    this.repository = repository;
    this.client = client;
    this.mapper = mapper;
    this.evaluator = evaluator;
    this.snapshots = snapshots;
    this.classic = classic;
  }

  public void run(UUID execution, CollectionExecutionContext c) {
    var scope = Json.MAPPER.readValue(Json.write(c.config()), KubernetesScope.class);
    if (!scope.environmentId().equals(c.environment()))
      throw new IllegalArgumentException("Invalid scope");
    if (repository.connection(c.tenant(), c.environment()).isEmpty()) {
      Runnable heartbeat =
          () -> {
            if (!repository.heartbeat(c.tenant(), execution))
              throw new CollectionCancelledException();
          };
      var evidence =
          classic.collect(
              repository.environmentContext(c.tenant(), c.environment()), scope, heartbeat);
      var health =
          evaluator.evaluate(
              scope,
              evidence.resources(),
              evidence.events(),
              evidence.metrics(),
              evidence.coverage());
      heartbeat.run();
      snapshots.save(
          c.tenant(),
          execution,
          scope,
          new Snapshot(
              evidence.resources(),
              evidence.events(),
              evidence.metrics(),
              evidence.coverage(),
              health,
              evidence.observedAt()));
      return;
    }
    var connection =
        repository
            .connection(c.tenant(), c.environment())
            .orElseThrow(() -> new PlatformQueryException("PLATFORM_NOT_CONFIGURED"));
    var catalog = repository.catalog(c.tenant(), c.environment());
    var keys = new HashSet<String>();
    for (var key : catalog.path("metricKeys")) keys.add(key.asText());
    Runnable heartbeat =
        () -> {
          if (!repository.heartbeat(c.tenant(), execution))
            throw new CollectionCancelledException();
        };
    var budget = new PlatformQueryBudget();
    var coverage = new ArrayList<Coverage>();
    Instant observed = Instant.now();
    var inventory =
        query(
            connection,
            "inventory",
            DynatraceKubernetesQueries.inventory(scope),
            scope,
            budget,
            heartbeat,
            coverage,
            5000,
            true);
    var podInventory =
        query(
            connection,
            "podInventory",
            DynatraceKubernetesQueries.pods(scope),
            scope,
            budget,
            heartbeat,
            coverage,
            5000,
            true);
    var combined = Json.MAPPER.createArrayNode();
    var ids = new HashSet<String>();
    for (var source : List.of(inventory, podInventory))
      for (var row : source) if (ids.add(row.path("id").asText())) combined.add(row);
    var resources = mapper.resources(combined, scope, observed);
    if (resources.size() < combined.size() && scope.namespaces().isEmpty())
      partial(coverage, "inventory", "IDENTITY_OR_CONTRACT_GAPS");
    if (resources.stream().noneMatch(r -> r.kind().equals("CLUSTER")))
      partial(coverage, "inventory", "CLUSTER_NOT_OBSERVED");
    var eventRecords =
        query(
            connection,
            "events",
            DynatraceKubernetesQueries.events(scope),
            scope,
            budget,
            heartbeat,
            coverage,
            2000,
            scope.events());
    var events = mapper.events(eventRecords, scope, resources);
    var metrics = new ArrayList<Metric>();
    for (var entry :
        Map.of(
                "pods",
                "dt.kubernetes.pods",
                "nodes",
                "dt.kubernetes.node.conditions",
                "restarts",
                "dt.kubernetes.container.restarts",
                "oom",
                "dt.kubernetes.container.oom_kills")
            .entrySet()
            .stream()
            .sorted(Map.Entry.comparingByKey())
            .toList()) {
      boolean requested = Set.of("pods", "nodes").contains(entry.getKey()) || scope.stability();
      if (requested && !keys.contains(entry.getValue())) {
        coverage.add(new Coverage(entry.getKey(), "UNAVAILABLE", "METRIC_NOT_DISCOVERED", 0, -1));
        continue;
      }
      var records =
          query(
              connection,
              entry.getKey(),
              DynatraceKubernetesQueries.metric(scope, entry.getValue()),
              scope,
              budget,
              heartbeat,
              coverage,
              2000,
              requested);
      var mapped = mapper.metrics(records, entry.getValue());
      if (mapped.size() < records.size()) partial(coverage, entry.getKey(), "METRIC_CONTRACT_GAPS");
      metrics.addAll(mapped);
    }
    var health = evaluator.evaluate(scope, resources, events, metrics, coverage);
    heartbeat.run();
    snapshots.save(
        c.tenant(),
        execution,
        scope,
        new Snapshot(
            resources, events, List.copyOf(metrics), List.copyOf(coverage), health, observed));
  }

  private JsonNode query(
      PlatformConnection c,
      String source,
      String query,
      KubernetesScope scope,
      PlatformQueryBudget budget,
      Runnable heartbeat,
      List<Coverage> coverage,
      int limit,
      boolean enabled) {
    if (!enabled) {
      coverage.add(new Coverage(source, "SKIPPED", "NOT_SELECTED", 0, 0));
      return Json.read("[]");
    }
    try {
      var response = client.query(c, query, scope.from(), scope.to(), budget, heartbeat);
      String state =
          response.partial() || response.records().size() > limit
              ? "PARTIAL"
              : response.records().isEmpty() ? "EMPTY" : "COMPLETE";
      coverage.add(
          new Coverage(
              source,
              state,
              state.equals("PARTIAL") ? "SOURCE_LIMIT_OR_WARNING" : "",
              Math.min(limit, response.records().size()),
              response.scannedBytes()));
      var values = Json.MAPPER.createArrayNode();
      for (int i = 0; i < Math.min(limit, response.records().size()); i++)
        values.add(response.records().get(i));
      return values;
    } catch (PlatformQueryException e) {
      coverage.add(new Coverage(source, "UNAVAILABLE", e.getMessage(), 0, -1));
      return Json.read("[]");
    }
  }

  private static void partial(List<Coverage> coverage, String source, String code) {
    for (int i = 0; i < coverage.size(); i++)
      if (coverage.get(i).source().equals(source)) {
        var previous = coverage.get(i);
        coverage.set(
            i, new Coverage(source, "PARTIAL", code, previous.records(), previous.scannedBytes()));
        return;
      }
  }
}
