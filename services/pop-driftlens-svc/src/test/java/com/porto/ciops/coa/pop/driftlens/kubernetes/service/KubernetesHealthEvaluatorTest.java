package com.porto.ciops.coa.pop.driftlens.kubernetes.service;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class KubernetesHealthEvaluatorTest {
  final KubernetesHealthEvaluator evaluator = new KubernetesHealthEvaluator();
  final Instant start = Instant.parse("2026-12-01T12:00:00Z");
  final KubernetesScope scope =
      new KubernetesScope(
          UUID.randomUUID(), "cluster", List.of(), start, start.plusSeconds(600), true, true);
  final List<Coverage> coverage =
      List.of(
          new Coverage("inventory", "COMPLETE", "", 1, 1),
          new Coverage("pods", "COMPLETE", "", 1, 1),
          new Coverage("nodes", "COMPLETE", "", 1, 1),
          new Coverage("events", "COMPLETE", "", 1, 1));

  Resource workload(Integer desired, Integer ready) {
    return new Resource(
        "1",
        "uid",
        "DEPLOYMENT",
        "api",
        "prod",
        "",
        "deployment",
        "api",
        "",
        "",
        desired,
        ready,
        "HEALTHY",
        List.of(),
        start);
  }

  Metric pods(String condition, List<Double> values) {
    return new Metric(
        "dt.kubernetes.pods",
        "Pods",
        "pods",
        "prod",
        "api",
        "deployment",
        "",
        condition,
        "",
        "Running",
        start,
        60000,
        values);
  }

  Metric nodes() {
    return new Metric(
        "dt.kubernetes.node.conditions",
        "Ready",
        "count",
        "",
        "",
        "",
        "node",
        "Ready",
        "true",
        "",
        start,
        60000,
        Collections.nCopies(10, 1.0));
  }

  @Test
  void noDataIsInconclusiveRatherThanHealthy() {
    var health = evaluator.evaluate(scope, List.of(), List.of(), List.of(), List.of());
    assertThat(health.state()).isEqualTo("INCONCLUSIVE");
    assertThat(health.coverage()).isEqualTo("PARTIAL");
  }

  @Test
  void completeEvidenceCanProveHealthyWithinTheScope() {
    var health =
        evaluator.evaluate(
            scope,
            List.of(workload(2, 2)),
            List.of(),
            List.of(pods("Ready", Collections.nCopies(10, 2.0)), nodes()),
            coverage);
    assertThat(health.state()).isEqualTo("HEALTHY");
  }

  @Test
  void successfulEventQueryWithoutEventsDoesNotMakeHealthyMetricsInconclusive() {
    var sources =
        coverage.stream()
            .map(c -> c.source().equals("events") ? new Coverage("events", "EMPTY", "", 0, 1) : c)
            .toList();
    var health =
        evaluator.evaluate(
            scope,
            List.of(workload(2, 2)),
            List.of(),
            List.of(pods("Ready", Collections.nCopies(10, 2.0)), nodes()),
            sources);
    assertThat(health.state()).isEqualTo("HEALTHY");
    assertThat(health.coverage()).isEqualTo("COMPLETE");
  }

  @Test
  void evaluatesHundredsOfWorkloadsEvenWhenTheyShareOneNamespace() {
    var resources = new ArrayList<Resource>();
    var metrics = new ArrayList<Metric>();
    metrics.add(nodes());
    for (int i = 0; i < 350; i++) {
      var r = workload(1, 1);
      String name = "api-" + i;
      resources.add(
          new Resource(
              name,
              name,
              r.kind(),
              name,
              r.namespace(),
              "",
              "deployment",
              name,
              "",
              "",
              1,
              1,
              "HEALTHY",
              List.of(),
              start));
      metrics.add(
          new Metric(
              "dt.kubernetes.pods",
              "Pods",
              "pods",
              "prod",
              name,
              "deployment",
              "",
              i == 349 ? "NotReady" : "Ready",
              "",
              "Running",
              start,
              60000,
              Collections.nCopies(10, 1.0)));
    }
    var health = evaluator.evaluate(scope, resources, List.of(), metrics, coverage);
    assertThat(health.state()).isEqualTo("DEGRADED");
    assertThat(health.affectedWorkloads()).isEqualTo(1);
    assertThat(health.totalWorkloads()).isEqualTo(350);
    assertThat(health.tracks()).hasSize(351);
    assertThat(health.reasons()).noneMatch(r -> r.startsWith("WORKLOAD_LIMIT"));
  }

  @Test
  void omittedWorkloadTracksPreventACompleteScopeClaim() {
    var resources = new ArrayList<Resource>();
    var metrics = new ArrayList<Metric>();
    metrics.add(nodes());
    for (int i = 0; i < 1001; i++) {
      var r = workload(1, 1);
      String name = "api-" + i;
      resources.add(
          new Resource(
              name,
              name,
              r.kind(),
              name,
              r.namespace(),
              "",
              "deployment",
              name,
              "",
              "",
              1,
              1,
              "HEALTHY",
              List.of(),
              start));
      metrics.add(
          new Metric(
              "dt.kubernetes.pods",
              "Pods",
              "pods",
              "prod",
              name,
              "deployment",
              "",
              "Ready",
              "",
              "Running",
              start,
              60000,
              Collections.nCopies(10, 1.0)));
    }
    var health = evaluator.evaluate(scope, resources, List.of(), metrics, coverage);
    assertThat(health.coverage()).isEqualTo("PARTIAL");
    assertThat(health.state()).isEqualTo("INCONCLUSIVE");
    assertThat(health.reasons()).anyMatch(r -> r.startsWith("WORKLOAD_LIMIT"));
    assertThat(health.totalWorkloads()).isEqualTo(1001);
  }

  @Test
  void fiveMinutesOfMissingReadinessDegradesAndRecoveryRemainsVisible() {
    var values = new ArrayList<>(Collections.nCopies(10, 0.0));
    for (int i = 0; i < 5; i++) values.set(i, 1.0);
    var health =
        evaluator.evaluate(
            scope,
            List.of(workload(2, 2)),
            List.of(),
            List.of(pods("Ready", Collections.nCopies(10, 1.0)), pods("NotReady", values), nodes()),
            coverage);
    assertThat(health.state()).isEqualTo("DEGRADED");
    assertThat(health.affectedWorkloads()).isEqualTo(1);
    assertThat(health.tracks().get(1).states().get(4)).isEqualTo("DEGRADED");
    assertThat(health.tracks().get(1).states().get(5)).isEqualTo("HEALTHY");
  }

  @Test
  void gapsResetPersistenceAndAreNeverConvertedToZero() {
    var values = Arrays.asList(1.0, 1.0, 1.0, null, 1.0, 1.0, 1.0, null, null, null);
    var health =
        evaluator.evaluate(
            scope,
            List.of(workload(1, 0)),
            List.of(),
            List.of(pods("NotReady", values), nodes()),
            coverage);
    assertThat(health.state()).isEqualTo("ATTENTION");
    assertThat(health.tracks().get(1).states().get(3)).isEqualTo("INCONCLUSIVE");
  }

  @Test
  void partialCoveragePreservesAProvenFailure() {
    var health =
        evaluator.evaluate(
            scope,
            List.of(workload(1, 0)),
            List.of(),
            List.of(pods("NotReady", Collections.nCopies(10, 1.0))),
            List.of());
    assertThat(health.state()).isEqualTo("DEGRADED");
    assertThat(health.coverage()).isEqualTo("PARTIAL");
  }

  @Test
  void currentInventoryIsNotProjectedBackIntoThePast() {
    var health = evaluator.evaluate(scope, List.of(workload(1, 0)), List.of(), List.of(), coverage);
    assertThat(health.state()).isEqualTo("INCONCLUSIVE");
    assertThat(health.tracks().get(1).states()).containsOnly("INCONCLUSIVE");
  }

  @Test
  void validatesCostBoundsAndScope() {
    assertThatIllegalArgumentException()
        .isThrownBy(
            () ->
                new KubernetesScope(
                    scope.environmentId(),
                    "x\"|fetch logs",
                    List.of(),
                    start,
                    start.plusSeconds(600),
                    true,
                    true));
    assertThatIllegalArgumentException()
        .isThrownBy(
            () ->
                new KubernetesScope(
                    scope.environmentId(),
                    "cluster",
                    List.of(),
                    start,
                    start.plusSeconds(90000),
                    true,
                    true));
    var daily =
        new KubernetesScope(
            scope.environmentId(),
            "cluster",
            List.of("b", "a", "b"),
            start,
            start.plusSeconds(86400),
            true,
            true);
    assertThat(daily.namespaces()).containsExactly("a", "b");
    assertThat(86400 / daily.intervalSeconds()).isLessThanOrEqualTo(360);
  }
}
