package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.*;
import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class DynatraceKubernetesMapperTest {
  final DynatraceKubernetesMapper mapper = new DynatraceKubernetesMapper(new PayloadNormalizer());
  final Instant start = Instant.parse("2026-12-01T12:00:00Z");
  final KubernetesScope scope =
      new KubernetesScope(
          UUID.randomUUID(), "cluster", List.of(), start, start.plusSeconds(3600), true, true);

  @Test
  void recognizesCompletedJobsAndDoesNotTreatRunningAsReady() {
    var raw =
        Json.read(
            """
            [{"id":"job","uid":"u1","type":"K8S_JOB","k8s.cluster.uid":"cluster","phase":"Succeeded","name":"job"},
             {"id":"pod","uid":"u2","type":"K8S_POD","k8s.cluster.uid":"cluster","phase":"Running","name":"pod"}]
            """);
    var values = mapper.resources(raw, scope, start);
    assertThat(values.getFirst().state()).isEqualTo("HEALTHY");
    assertThat(values.get(1).state()).isEqualTo("INCONCLUSIVE");
  }

  @Test
  void resolvesTheReplicaSetOwnerChain() {
    var values =
        mapper.resources(
            Json.read(
                """
                [{"id":"d","uid":"du","type":"K8S_DEPLOYMENT","k8s.cluster.uid":"cluster"},
                 {"id":"r","uid":"ru","type":"K8S_REPLICASET","k8s.cluster.uid":"cluster","owners":[{"uid":"du","controller":true}]},
                 {"id":"p","uid":"pu","type":"K8S_POD","k8s.cluster.uid":"cluster","owners":[{"uid":"ru","controller":true}]}]
                """),
            scope,
            start);
    assertThat(values.getLast().parentUid()).isEqualTo("du");
  }

  @Test
  void deduplicatesCumulativeEventsAndSanitizesMessages() {
    String record =
        """
        {"dt.kubernetes.event.uid":"event-1","dt.kubernetes.event.count":%d,"dt.kubernetes.event.reason":"BackOff",
         "dt.kubernetes.event.message":"Bearer sensitive-value", "timestamp":"%s"}
        """;
    var events =
        mapper.events(
            Json.read(
                "["
                    + record.formatted(3, start)
                    + ","
                    + record.formatted(5, start.plusSeconds(60))
                    + "]"),
            scope,
            List.of());
    assertThat(events).hasSize(1);
    assertThat(events.getFirst().occurrences()).isEqualTo(5);
    assertThat(events.getFirst().message()).doesNotContain("sensitive-value");
  }

  @Test
  void countSpanningOutsideTheWindowIsNotAnExactWindowCount() {
    var events =
        mapper.events(
            Json.read(
                """
                [{"k8s.event.uid":"x","k8s.event.count":100,"k8s.event.first_seen":"2026-11-30T12:00:00Z","timestamp":"2026-12-01T12:30:00Z"}]
                """),
            scope,
            List.of());
    assertThat(events.getFirst().countKnown()).isFalse();
  }

  @Test
  void preservesMissingMetricSamplesAndRejectsMalformedSeries() {
    var metrics =
        mapper.metrics(
            Json.read(
                """
                [{"timeframe":{"start":"2026-12-01T12:00:00Z"},"interval":60000000000,"value":[1,null,3]},
                 {"value":[9]}]
                """),
            "dt.kubernetes.container.restarts");
    assertThat(metrics).hasSize(1);
    assertThat(metrics.getFirst().values()).containsExactly(1.0, null, 3.0);
    assertThat(metrics.getFirst().intervalMillis()).isEqualTo(60000);
  }

  @Test
  void queryTemplatesKeepSelectorsOutOfExecutableDql() {
    assertThat(DynatraceKubernetesQueries.events(scope)).contains("k8s.cluster.uid == \"cluster\"");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> DynatraceKubernetesQueries.namespaces("x\" | fetch logs"));
  }
}
