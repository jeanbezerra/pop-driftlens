package com.porto.ciops.coa.pop.driftlens.kubernetes.service;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.*;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesScope;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes.DynatraceKubernetesMapper;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class KubernetesHealthEvaluator {
  public Health evaluate(
      KubernetesScope scope,
      List<Resource> resources,
      List<Event> events,
      List<Metric> metrics,
      List<Coverage> coverage) {
    long step = scope.intervalSeconds() * 1000L;
    Instant start = Instant.ofEpochMilli(Math.floorDiv(scope.from().toEpochMilli(), step) * step);
    int bins = (int) Math.ceil((scope.to().toEpochMilli() - start.toEpochMilli()) / (double) step);
    boolean complete =
        List.of("inventory", "pods", "nodes", "events").stream()
            .allMatch(
                source ->
                    coverage.stream()
                        .anyMatch(c -> c.source().equals(source) && completeSource(c)));
    complete =
        complete
            && coverage.stream()
                .filter(c -> !c.source().equals("podInventory"))
                .allMatch(c -> completeSource(c) || c.status().equals("SKIPPED"));
    var tracks = new ArrayList<Track>();
    var keys = new TreeSet<String>();
    for (var m : metrics)
      if (!m.workload().isBlank()
          && !Set.of("job", "cronjob").contains(m.kind().toLowerCase(Locale.ROOT)))
        keys.add(key(m));
    for (var r : resources)
      if (Set.of("DEPLOYMENT", "STATEFULSET", "DAEMONSET").contains(r.kind())
          && (r.desired() == null || r.desired() > 0))
        keys.add(r.namespace() + "|" + r.kind().toLowerCase(Locale.ROOT) + "|" + r.name());
    boolean tracksTruncated = keys.size() > 1000;
    complete = complete && !tracksTruncated;
    for (String key : keys.stream().limit(1000).toList()) {
      var group = metrics.stream().filter(m -> key(m).equals(key)).toList();
      var states = new ArrayList<String>();
      long unavailableMillis = 0;
      for (int i = 0; i < bins; i++) {
        Instant at = start.plusMillis(i * step);
        Double ready = sum(group, "dt.kubernetes.pods", at, true),
            other = sum(group, "dt.kubernetes.pods", at, false);
        String state = "INCONCLUSIVE";
        if (ready != null || other != null) {
          if (other != null && other > 0) {
            unavailableMillis += step;
            state =
                unavailableMillis >= Duration.ofMinutes(5).toMillis() ? "DEGRADED" : "ATTENTION";
          } else {
            unavailableMillis = 0;
            state =
                ready != null && ready > 0 && !missingPods(group, at) ? "HEALTHY" : "INCONCLUSIVE";
          }
        } else unavailableMillis = 0;
        if (positive(group, "dt.kubernetes.container.oom_kills", at)
            || positive(group, "dt.kubernetes.container.restarts", at))
          state = worse(state, "ATTENTION");
        states.add(state);
      }
      String[] parts = key.split("\\|", -1);
      tracks.add(new Track(parts[1] + "/" + parts[2], parts[0], start, step, List.copyOf(states)));
    }
    Set<String> expectedNodes = new HashSet<>();
    for (var r : resources) {
      if (scope.namespaces().isEmpty() && r.kind().equals("NODE")) expectedNodes.add(r.name());
      if (!scope.namespaces().isEmpty() && r.kind().equals("POD") && !r.node().isBlank())
        expectedNodes.add(r.node());
    }
    var cluster = new ArrayList<String>();
    for (int i = 0; i < bins; i++) {
      String state = tracks.isEmpty() ? "INCONCLUSIVE" : "HEALTHY";
      for (var track : tracks) state = worse(state, track.states().get(i));
      Instant at = start.plusMillis(i * step);
      var nodes =
          metrics.stream().filter(m -> m.key().equals("dt.kubernetes.node.conditions")).toList();
      var readyNodes = new HashSet<String>();
      for (var node : nodes) {
        if (!scope.namespaces().isEmpty() && !expectedNodes.contains(node.node())) continue;
        Double value = value(node, at);
        if (value == null) continue;
        if (node.condition().equals("Ready")
            && node.conditionStatus().equalsIgnoreCase("true")
            && value > 0) readyNodes.add(node.node());
        if (value > 0
            && (node.condition().equals("Ready") && !node.conditionStatus().equalsIgnoreCase("true")
                || Set.of("MemoryPressure", "DiskPressure", "PIDPressure", "NetworkUnavailable")
                        .contains(node.condition())
                    && node.conditionStatus().equalsIgnoreCase("true")))
          state = worse(state, "DEGRADED");
      }
      if (readyNodes.isEmpty() || !readyNodes.containsAll(expectedNodes) || !complete)
        state = worse(state, "INCONCLUSIVE");
      cluster.add(state);
    }
    tracks.addFirst(new Track(scope.clusterUid(), "", start, step, List.copyOf(cluster)));
    String state = "HEALTHY";
    for (String s : cluster) state = worse(state, s);
    if (events.stream().anyMatch(e -> e.type().equalsIgnoreCase("Warning")))
      state = worse(state, "ATTENTION");
    if (resources.isEmpty()) state = worse(state, "INCONCLUSIVE");
    var reasons = new ArrayList<String>();
    if (tracksTruncated)
      reasons.add(
          "WORKLOAD_LIMIT: timeline limitada a 1.000 workloads; restrinja os namespaces para"
              + " avaliar os demais");
    if (coverage.stream()
        .anyMatch(
            c ->
                c.source().equals("podInventory")
                    && !Set.of("COMPLETE", "EMPTY").contains(c.status())))
      reasons.add(
          "POD_INVENTORY_PARTIAL: detalhamento dos pods parcial; a saúde temporal usa métricas"
              + " agregadas por workload e condições dos nodes");
    if (!complete) reasons.add("COBERTURA_PARCIAL: consulte o resultado de cada fonte");
    if (cluster.contains("INCONCLUSIVE"))
      reasons.add("Há intervalos sem evidência suficiente; eles não representam recuperação");
    if (events.stream().anyMatch(e -> e.type().equalsIgnoreCase("Warning")))
      reasons.add("Eventos Warning observados no período; verificar motivo e recurso");
    long affected = tracks.stream().skip(1).filter(t -> t.states().contains("DEGRADED")).count();
    long total =
        resources.stream().filter(r -> DynatraceKubernetesMapper.isWorkload(r.kind())).count();
    String observation = "HEALTHY";
    for (var r : resources)
      if (!Set.of("CLUSTER", "NAMESPACE", "REPLICASET").contains(r.kind()))
        observation = worse(observation, r.state());
    if (resources.isEmpty()) observation = "INCONCLUSIVE";
    String message =
        affected > 0
            ? affected + " workload(s) com readiness degradada por pelo menos 5 minutos"
            : switch (state) {
              case "HEALTHY" -> "Sem degradação observada no escopo e período analisados";
              case "ATTENTION" -> "Sinais de instabilidade no período; consulte as evidências";
              case "DEGRADED" -> "Condições de degradação observadas nos nodes";
              default -> "Não há evidências suficientes para concluir sobre todo o período";
            };
    return new Health(
        state,
        complete
                && !cluster.contains("INCONCLUSIVE")
                && coverage.stream()
                    .allMatch(
                        c -> completeSource(c) || Set.of("EMPTY", "SKIPPED").contains(c.status()))
            ? "COMPLETE"
            : "PARTIAL",
        "kubernetes-health-v1",
        message,
        affected,
        total,
        observation,
        List.copyOf(reasons),
        List.copyOf(tracks));
  }

  private static boolean completeSource(Coverage c) {
    return c.status().equals("COMPLETE")
        || c.source().equals("events") && c.status().equals("EMPTY");
  }

  private static String key(Metric m) {
    return m.namespace() + "|" + m.kind().toLowerCase(Locale.ROOT) + "|" + m.workload();
  }

  private static boolean positive(List<Metric> metrics, String key, Instant at) {
    return metrics.stream()
        .filter(m -> m.key().equals(key))
        .map(m -> value(m, at))
        .anyMatch(v -> v != null && v > 0);
  }

  private static boolean missingPods(List<Metric> group, Instant at) {
    return group.stream()
        .filter(
            m ->
                m.key().equals("dt.kubernetes.pods")
                    && !Set.of("Succeeded", "Failed").contains(m.phase()))
        .anyMatch(m -> value(m, at) == null);
  }

  private static Double sum(List<Metric> metrics, String key, Instant at, boolean ready) {
    Double total = null;
    for (var m : metrics)
      if (m.key().equals(key)
          && !Set.of("Succeeded", "Failed").contains(m.phase())
          && m.condition().equals("Ready") == ready) {
        Double value = value(m, at);
        if (value != null) total = (total == null ? 0 : total) + value;
      }
    return total;
  }

  private static Double value(Metric m, Instant at) {
    long delta = at.toEpochMilli() - m.from().toEpochMilli();
    if (delta < 0 || delta % m.intervalMillis() != 0) return null;
    long i = delta / m.intervalMillis();
    return i < m.values().size() ? m.values().get((int) i) : null;
  }

  public static String worse(String a, String b) {
    return rank(a) >= rank(b) ? a : b;
  }

  private static int rank(String state) {
    return switch (state) {
      case "CRITICAL" -> 4;
      case "DEGRADED" -> 3;
      case "ATTENTION" -> 2;
      case "INCONCLUSIVE" -> 1;
      default -> 0;
    };
  }
}
