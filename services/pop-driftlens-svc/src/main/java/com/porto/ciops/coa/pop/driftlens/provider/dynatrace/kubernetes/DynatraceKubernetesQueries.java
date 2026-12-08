package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.util.*;

public final class DynatraceKubernetesQueries {
  private DynatraceKubernetesQueries() {}

  public static final String CLUSTERS =
      "smartscapeNodes K8S_CLUSTER | fields id, name, k8s.cluster.uid, k8s.cluster.name | sort"
          + " k8s.cluster.name | limit 101";
  public static final String METRICS =
      "metrics from:-2h | filter startsWith(metric.key, \"dt.kubernetes.\") | fields metric.key |"
          + " limit 501";

  private static String quote(String value) {
    return Json.write(value);
  }

  public static String filter(KubernetesScope s, boolean clusterOnly) {
    String value = "k8s.cluster.uid == " + quote(s.clusterUid());
    if (!clusterOnly && !s.namespaces().isEmpty())
      value +=
          " and in(k8s.namespace.name, array("
              + String.join(
                  ",", s.namespaces().stream().map(DynatraceKubernetesQueries::quote).toList())
              + "))";
    return value;
  }

  public static String inventory(KubernetesScope s) {
    return inventory(s, false);
  }

  public static String pods(KubernetesScope s) {
    return inventory(s, true);
  }

  private static String inventory(KubernetesScope s, boolean pods) {
    return (pods
            ? "smartscapeNodes K8S_POD"
            : "smartscapeNodes { K8S_CLUSTER, K8S_NAMESPACE, K8S_NODE, K8S_DEPLOYMENT,"
                + " K8S_STATEFULSET, K8S_DAEMONSET, K8S_JOB, K8S_CRONJOB, K8S_REPLICASET }")
        + " | filter "
        + filter(s, true)
        + (s.namespaces().isEmpty()
            ? ""
            : " and (in(type, array(\"K8S_CLUSTER\",\"K8S_NODE\")) or " + filter(s, false) + ")")
        + " | parse k8s.object, \"JSON:o\" | fields id, type, name, k8s.cluster.uid,"
        + " k8s.namespace.name, k8s.workload.name, k8s.workload.kind, k8s.pod.name, k8s.pod.uid,"
        + " k8s.node.name, uid=o[metadata][uid], owners=o[metadata][ownerReferences],"
        + " phase=o[status][phase], conditions=o[status][conditions], desired=o[spec][replicas],"
        + " ready=o[status][readyReplicas], desiredScheduled=o[status][desiredNumberScheduled],"
        + " readyScheduled=o[status][numberReady], node=o[spec][nodeName],"
        + " containers=o[status][containerStatuses], generation=o[metadata][generation],"
        + " observedGeneration=o[status][observedGeneration] | sort type, name | limit 5001";
  }

  public static String namespaces(String uid) {
    if (uid == null || !uid.matches("[a-zA-Z0-9._:-]{1,200}")) throw new IllegalArgumentException();
    return "smartscapeNodes K8S_NAMESPACE | filter k8s.cluster.uid == "
        + quote(uid)
        + " | fields name=k8s.namespace.name | sort name | limit 501";
  }

  public static String events(KubernetesScope s) {
    return "fetch events | filter "
        + filter(s, false)
        + " | filter event.provider == \"KUBERNETES_EVENT\" or event.kind == \"K8S_EVENT\" or"
        + " event.provider == \"K8S\" | fields timestamp, event.id, event.name, event.type,"
        + " event.provider, event.reason, event.message, k8s.*, dt.kubernetes.* | sort timestamp"
        + " desc | limit 2001";
  }

  public static String metric(KubernetesScope s, String key) {
    String by = "k8s.namespace.name,k8s.workload.name,k8s.workload.kind";
    boolean nodes = key.equals("dt.kubernetes.node.conditions");
    if (nodes) by = "k8s.node.name,node_condition,condition_status";
    if (key.equals("dt.kubernetes.pods")) by += ",pod_condition,pod_phase";
    if (!Set.of(
            "dt.kubernetes.pods",
            "dt.kubernetes.node.conditions",
            "dt.kubernetes.container.restarts",
            "dt.kubernetes.container.oom_kills")
        .contains(key)) throw new IllegalArgumentException("Unsupported metric");
    return "timeseries value=sum("
        + key
        + ", rollup: avg), interval:"
        + s.intervalSeconds()
        + "s, filter:{"
        + filter(s, nodes)
        + "}, by:{"
        + by
        + "} | limit 2001";
  }
}
