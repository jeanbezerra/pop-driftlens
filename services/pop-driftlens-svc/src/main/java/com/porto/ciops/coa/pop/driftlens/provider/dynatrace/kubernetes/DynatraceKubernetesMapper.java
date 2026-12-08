package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.*;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesScope;
import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
public class DynatraceKubernetesMapper {
  private final PayloadNormalizer sanitizer;

  public DynatraceKubernetesMapper(PayloadNormalizer sanitizer) {
    this.sanitizer = sanitizer;
  }

  private static String text(JsonNode n, String... keys) {
    for (String key : keys)
      if (n.path(key).isValueNode() && !n.path(key).isNull()) return n.path(key).asText("");
    return "";
  }

  private static Integer integer(JsonNode n, String key) {
    return n.path(key).isNumber() ? n.path(key).asInt() : null;
  }

  public List<Resource> resources(JsonNode records, KubernetesScope scope, Instant observed) {
    var values = new ArrayList<Resource>();
    for (var raw : records) {
      var n = sanitizer.sanitize(raw);
      if (!scope.clusterUid().equals(text(n, "k8s.cluster.uid"))) continue;
      String kind = text(n, "type").replace("K8S_", "");
      String namespace = text(n, "k8s.namespace.name");
      if (!scope.namespaces().isEmpty()
          && !Set.of("CLUSTER", "NODE").contains(kind)
          && !scope.namespaces().contains(namespace)) continue;
      String id = text(n, "id"), uid = text(n, "uid", "k8s.pod.uid");
      if (id.isBlank() || kind.isBlank()) continue;
      String parent = "";
      for (var owner : n.path("owners"))
        if (parent.isBlank() || owner.path("controller").asBoolean(false))
          parent = text(owner, "uid");
      var reasons = new ArrayList<String>();
      String state = "INCONCLUSIVE";
      Integer desired = integer(n, kind.equals("DAEMONSET") ? "desiredScheduled" : "desired");
      Integer ready = integer(n, kind.equals("DAEMONSET") ? "readyScheduled" : "ready");
      if (desired != null
          && desired > 0
          && ready == null
          && integer(n, "observedGeneration") != null
          && (integer(n, "generation") == null
              || integer(n, "observedGeneration") >= integer(n, "generation"))) ready = 0;
      if (desired != null && ready != null) state = ready >= desired ? "HEALTHY" : "DEGRADED";
      if (desired != null && desired == 0) state = "HEALTHY";
      if (desired != null && ready != null && ready < desired) reasons.add("REPLICAS_UNAVAILABLE");
      for (var condition : n.path("conditions")) {
        String type = text(condition, "type"), status = text(condition, "status");
        if (type.equals("Ready") && !state.equals("DEGRADED"))
          state = status.equalsIgnoreCase("true") ? "HEALTHY" : "DEGRADED";
        if (Set.of("MemoryPressure", "DiskPressure", "PIDPressure", "NetworkUnavailable")
                .contains(type)
            && status.equalsIgnoreCase("true")) {
          reasons.add(type);
          state = "DEGRADED";
        }
        if (text(condition, "reason").equals("ProgressDeadlineExceeded")
            || type.equals("Failed") && status.equalsIgnoreCase("true")) {
          reasons.add(text(condition, "reason", "type"));
          state = "DEGRADED";
        }
        if (type.equals("Complete") && status.equalsIgnoreCase("true") && kind.equals("JOB"))
          state = "HEALTHY";
      }
      if ("Succeeded".equals(text(n, "phase"))) state = "HEALTHY";
      if ("Failed".equals(text(n, "phase"))) {
        state = "DEGRADED";
        reasons.add("POD_FAILED");
      }
      for (var container : n.path("containers")) {
        String reason = text(container.path("state").path("waiting"), "reason");
        if (Set.of("CrashLoopBackOff", "ImagePullBackOff", "ErrImagePull").contains(reason)) {
          reasons.add(reason);
          if (!state.equals("DEGRADED")) state = "ATTENTION";
        }
      }
      if (integer(n, "generation") != null
          && integer(n, "observedGeneration") != null
          && integer(n, "generation") > integer(n, "observedGeneration")) {
        state = "INCONCLUSIVE";
        reasons.add("STATUS_NOT_OBSERVED");
      }
      if (Set.of("CLUSTER", "NAMESPACE", "REPLICASET").contains(kind)) state = "INCONCLUSIVE";
      values.add(
          new Resource(
              id,
              uid,
              kind,
              text(n, "name", "k8s.pod.name", "k8s.workload.name", "k8s.node.name"),
              namespace,
              parent,
              text(n, "k8s.workload.kind"),
              text(n, "k8s.workload.name"),
              text(n, "node", "k8s.node.name"),
              text(n, "phase"),
              desired,
              ready,
              state,
              List.copyOf(reasons),
              observed));
    }
    // Resolve Pod -> ReplicaSet -> Deployment without counting the intermediate controller twice.
    Map<String, Resource> byUid = new HashMap<>();
    values.forEach(
        r -> {
          if (!r.uid().isBlank()) byUid.put(r.uid(), r);
        });
    return values.stream()
        .map(
            r -> {
              String parent = r.parentUid();
              for (int hops = 0; hops < 6; hops++) {
                var owner = byUid.get(parent);
                if (owner == null
                    || !Set.of("REPLICASET", "JOB").contains(owner.kind())
                    || owner.parentUid().isBlank()) break;
                parent = owner.parentUid();
              }
              var workload = byUid.get(parent);
              String workloadName =
                  isWorkload(r.kind())
                      ? r.name()
                      : workload != null && isWorkload(workload.kind())
                          ? workload.name()
                          : r.workload();
              return new Resource(
                  r.id(),
                  r.uid(),
                  r.kind(),
                  r.name(),
                  r.namespace(),
                  parent,
                  isWorkload(r.kind())
                      ? r.kind().toLowerCase(Locale.ROOT)
                      : workload != null
                          ? workload.kind().toLowerCase(Locale.ROOT)
                          : r.workloadKind(),
                  workloadName,
                  r.node(),
                  r.phase(),
                  r.desired(),
                  r.ready(),
                  r.state(),
                  r.reasons(),
                  r.observedAt());
            })
        .toList();
  }

  public List<Event> events(JsonNode records, KubernetesScope scope, List<Resource> resources) {
    var byUid = new HashMap<String, Resource>();
    resources.forEach(
        r -> {
          if (!r.uid().isBlank()) byUid.put(r.uid(), r);
        });
    var result = new LinkedHashMap<String, Event>();
    for (var raw : records) {
      var n = sanitizer.sanitize(raw);
      String uid =
          text(
              n,
              "dt.kubernetes.event.involved_object.uid",
              "k8s.event.involved_object.uid",
              "k8s.pod.uid");
      String name =
          text(
              n,
              "dt.kubernetes.event.involved_object.name",
              "k8s.event.involved_object.name",
              "k8s.pod.name");
      String kind =
          text(n, "dt.kubernetes.event.involved_object.kind", "k8s.event.involved_object.kind")
              .replace("K8S_", "")
              .toUpperCase(Locale.ROOT);
      String ns = text(n, "k8s.namespace.name", "dt.kubernetes.event.involved_object.namespace");
      String workload = text(n, "k8s.workload.name");
      String workloadKind = text(n, "k8s.workload.kind").toLowerCase(Locale.ROOT);
      Resource object = byUid.get(uid);
      if (object != null) {
        name = object.name();
        ns = object.namespace();
        kind = object.kind();
        var owner = byUid.get(object.parentUid());
        if (owner != null) {
          workload = owner.name();
          workloadKind = owner.kind().toLowerCase(Locale.ROOT);
        }
        if (isWorkload(object.kind())) workloadKind = object.kind().toLowerCase(Locale.ROOT);
        if (isWorkload(object.kind())) workload = object.name();
      }
      if (!scope.namespaces().isEmpty() && !scope.namespaces().contains(ns)) continue;
      String reason = text(n, "dt.kubernetes.event.reason", "k8s.event.reason", "event.reason");
      String message =
          text(
              n, "dt.kubernetes.event.message", "k8s.event.message", "event.message", "event.name");
      boolean sourceTime =
          time(n, "dt.kubernetes.event.first_seen", "k8s.event.first_seen") != null
              && time(n, "dt.kubernetes.event.last_seen", "k8s.event.last_seen") != null;
      Instant first =
          time(n, "dt.kubernetes.event.first_seen", "k8s.event.first_seen", "timestamp");
      Instant last = time(n, "dt.kubernetes.event.last_seen", "k8s.event.last_seen", "timestamp");
      if (first == null || last == null) continue;
      if (last.isBefore(first)) last = first;
      JsonNode count = n.path("dt.kubernetes.event.count");
      if (!count.isNumber()) count = n.path("k8s.event.count");
      boolean countKnown =
          sourceTime
              && count.isNumber()
              && count.asLong() > 0
              && !first.isBefore(scope.from())
              && !last.isAfter(scope.to());
      long occurrences = count.isNumber() ? Math.max(1, count.asLong()) : 1;
      String id = text(n, "dt.kubernetes.event.uid", "k8s.event.uid", "event.id");
      if (id.isBlank())
        id =
            Json.hash(
                scope.clusterUid()
                    + "|"
                    + uid
                    + "|"
                    + name
                    + "|"
                    + reason
                    + "|"
                    + message
                    + "|"
                    + first);
      var event =
          new Event(
              id,
              uid,
              kind,
              name,
              ns,
              workloadKind,
              workload,
              reason,
              message.length() > 2000 ? message.substring(0, 2000) : message,
              text(n, "dt.kubernetes.event.type", "k8s.event.type", "event.type"),
              first,
              last,
              occurrences,
              countKnown,
              sourceTime ? "SOURCE_EVENT_TIME" : "DYNATRACE_OBSERVATION_TIME",
              text(n, "event.provider"));
      Event previous = result.get(id);
      if (previous == null || !previous.lastSeen().isAfter(last)) result.put(id, event);
    }
    return result.values().stream()
        .sorted(Comparator.comparing(Event::lastSeen).reversed().thenComparing(Event::id))
        .toList();
  }

  public List<Metric> metrics(JsonNode records, String key) {
    var result = new ArrayList<Metric>();
    for (var n : records) {
      if (!n.path("value").isArray()) continue;
      Instant start = time(n.path("timeframe"), "start");
      long interval = interval(n.path("interval"));
      if (start == null || interval < 1000 || n.path("value").size() > 361) continue;
      var points = new ArrayList<Double>();
      for (var v : n.path("value"))
        points.add(v.isNumber() && Double.isFinite(v.asDouble()) ? v.asDouble() : null);
      String label =
          switch (key) {
            case "dt.kubernetes.pods" -> "Pods";
            case "dt.kubernetes.node.conditions" -> "Condição do node";
            case "dt.kubernetes.container.oom_kills" -> "OOM kills";
            default -> "Reinícios";
          };
      result.add(
          new Metric(
              key,
              label,
              key.equals("dt.kubernetes.pods") ? "pods" : "contagem",
              text(n, "k8s.namespace.name"),
              text(n, "k8s.workload.name"),
              text(n, "k8s.workload.kind"),
              text(n, "k8s.node.name"),
              text(n, "pod_condition", "node_condition"),
              text(n, "condition_status"),
              text(n, "pod_phase"),
              start,
              interval,
              Collections.unmodifiableList(points)));
    }
    return result;
  }

  private static long interval(JsonNode value) {
    try {
      String s = value.asText("");
      if (s.startsWith("P")) return Duration.parse(s).toMillis();
      return Long.parseLong(s) / 1000000; // Grail Duration is serialized in nanoseconds.
    } catch (RuntimeException ignored) {
      return 0;
    }
  }

  private static Instant time(JsonNode n, String... keys) {
    for (String key : keys)
      try {
        if (n.path(key).isString()) return Instant.parse(n.path(key).asText());
      } catch (RuntimeException ignored) {
      }
    return null;
  }

  public static boolean isWorkload(String kind) {
    return Set.of("DEPLOYMENT", "STATEFULSET", "DAEMONSET", "JOB", "CRONJOB")
        .contains(kind.toUpperCase(Locale.ROOT));
  }
}
