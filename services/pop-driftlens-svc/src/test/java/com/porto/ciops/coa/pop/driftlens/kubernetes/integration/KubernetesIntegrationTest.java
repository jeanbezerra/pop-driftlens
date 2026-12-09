package com.porto.ciops.coa.pop.driftlens.kubernetes.integration;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionSubmission;
import com.porto.ciops.coa.pop.driftlens.collection.queue.ExecutionQueue;
import com.porto.ciops.coa.pop.driftlens.collection.repository.*;
import com.porto.ciops.coa.pop.driftlens.kubernetes.model.*;
import com.porto.ciops.coa.pop.driftlens.kubernetes.repository.KubernetesRepository;
import com.porto.ciops.coa.pop.driftlens.kubernetes.service.*;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes.*;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.support.configuration.TestAuthenticationConfiguration;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
    properties = {
      "spring.quartz.auto-startup=false",
      "logging.level.root=WARN",
      "driftlens.auth.directory=target/kubernetes-test-security"
    })
@Import(TestAuthenticationConfiguration.class)
@Transactional
class KubernetesIntegrationTest {
  @Autowired JdbcClient jdbc;
  @Autowired KubernetesRepository repository;
  @Autowired KubernetesAnalysisService service;
  @Autowired KubernetesAnalysisRunner runner;
  @Autowired KubernetesSnapshotService snapshots;
  @Autowired CollectionExecutionRepository executions;
  @Autowired ExecutionQueue queue;
  @Autowired com.porto.ciops.coa.pop.driftlens.provider.service.EnvironmentService environments;
  @Autowired com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService credentials;
  @Autowired com.porto.ciops.coa.pop.driftlens.collection.service.CollectionService collections;
  @Autowired com.porto.ciops.coa.pop.driftlens.collection.service.CollectionScheduler scheduler;
  @MockitoBean DynatracePlatformClient client;
  @MockitoBean com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy destinations;
  UUID tenant, environment, definition, execution;
  AccessScope access;
  KubernetesScope scope;
  final Instant from = Instant.parse("2026-12-01T12:00:00Z");

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    PostgresTestDatabase.configure(registry);
  }

  @BeforeEach
  void setup() {
    when(destinations.validate(anyString())).thenAnswer(i -> java.net.URI.create(i.getArgument(0)));
    tenant = UUID.randomUUID();
    environment = UUID.randomUUID();
    execution = UUID.randomUUID();
    access = new AccessScope(tenant, List.of(environment), "operator");
    scope =
        new KubernetesScope(
            environment, "cluster", List.of(), from, from.plusSeconds(600), true, false);
    jdbc.sql("INSERT INTO pop_driftlens_svc.tenant(id,name) VALUES (:id,'kubernetes-test')")
        .param("id", tenant)
        .update();
    jdbc.sql(
            "INSERT INTO"
                + " pop_driftlens_svc.provider_environment(id,tenant_id,provider_id,name,base_url,secret_ref)"
                + " VALUES"
                + " (:id,:tenant,'DYNATRACE','test','https://test.live.dynatrace.com','env:UNUSED')")
        .param("id", environment)
        .param("tenant", tenant)
        .update();
    repository.saveConnection(tenant, environment, "https://test.apps.dynatrace.com", "env:UNUSED");
    repository.saveCatalog(
        tenant,
        environment,
        new PlatformConnection("https://test.apps.dynatrace.com", "env:UNUSED"),
        Map.of(
            "clusters",
            List.of(Map.of("uid", "cluster")),
            "metricKeys",
            List.of("dt.kubernetes.pods", "dt.kubernetes.node.conditions")));
    definition = collections.save(access, null, environment,
        com.porto.ciops.coa.pop.driftlens.shared.model.DomainType.KUBERNETES,
        Json.read("{\"clusterUid\":\"cluster\",\"lookbackSeconds\":600,\"events\":true,\"stability\":false}"), 300, false);
    when(client.query(any(), anyString(), any(), any(), any(), any()))
        .thenAnswer(
            invocation -> {
              String query = invocation.getArgument(1);
              String raw =
                  query.startsWith("smartscapeNodes K8S_POD")
                      ? "[]"
                      : query.startsWith("smartscapeNodes")
                          ? """
                          [{"id":"cluster","type":"K8S_CLUSTER","k8s.cluster.uid":"cluster","name":"cluster"},
                           {"id":"deployment","uid":"deployment-uid","type":"K8S_DEPLOYMENT","k8s.cluster.uid":"cluster","k8s.namespace.name":"prod","name":"api","desired":1,"ready":1}]
                          """
                          : query.startsWith("fetch events")
                              ? """
                              [{"event.id":"event1","k8s.event.type":"Normal","k8s.event.reason":"Started","k8s.event.count":1,"k8s.namespace.name":"prod","k8s.event.involved_object.kind":"Pod","k8s.event.involved_object.name":"api-pod","timestamp":"2026-12-01T12:00:00Z"},
                               {"event.id":"event2","k8s.event.type":"Warning","k8s.event.reason":"100%","k8s.event.count":1,"k8s.namespace.name":"dev","timestamp":"2026-12-01T12:01:00Z"}]
                              """
                              : query.contains("dt.kubernetes.pods")
                                  ? """
                                  [{"timeframe":{"start":"2026-12-01T12:00:00Z"},"interval":60000000000,"value":[1,1,1,1,1,1,1,1,1,1],"k8s.namespace.name":"prod","k8s.workload.name":"api","k8s.workload.kind":"deployment","pod_condition":"Ready","pod_phase":"Running"}]
                                  """
                                  : """
                                  [{"timeframe":{"start":"2026-12-01T12:00:00Z"},"interval":60000000000,"value":[1,1,1,1,1,1,1,1,1,1],"k8s.node.name":"node","node_condition":"Ready","condition_status":true}]
                                  """;
              return new PlatformQueryResult(Json.read(raw), false, 1024);
            });
  }

  void execute() {
    queue.submit(
        new CollectionSubmission(
            execution, tenant, definition, "FULL_SYNC", null, Json.read(Json.write(scope))));
    assertThat(executions.claim()).contains(execution);
    runner.run(execution, executions.findContext(execution));
  }

  @Test
  void reusesPreparedCredentialsAndPreservesDiscoveryWhenTheConnectionIsUnchanged() {
    var request = new com.porto.ciops.coa.pop.driftlens.credential.dto.CredentialRequest(
        "Platform já cadastrada", "DYNATRACE", "PLATFORM_TOKEN", "test-platform-token-value", true, null);
    UUID credential = credentials.save(access, null, request);
    service.configure(access, environment, "https://test.apps.dynatrace.com", credential);
    var connection = repository.connection(tenant, environment).orElseThrow();
    repository.saveCatalog(tenant, environment, connection,
        Map.of("checkedAt", Instant.now().toString(), "clusters", List.of(Map.of("uid", "cluster", "name", "Cluster"))));
    service.configure(access, environment, "https://test.apps.dynatrace.com", credential);
    var metadata = service.capabilities(access, environment);
    assertThat(metadata).containsEntry("credentialId", credential.toString())
        .containsEntry("credentialName", "Platform já cadastrada").containsEntry("prepared", true);
    assertThat(Json.write(metadata)).doesNotContain("test-platform-token-value", "secret_ref", "ciphertext");
    assertThat(repository.catalog(tenant, environment).path("clusters")).hasSize(1);
    assertThat(environments.environments(access).getFirst()).containsEntry("kubernetes_ready", true);
    var unrelated = new AccessScope(tenant, List.of(), "reader");
    assertThat(environments.environments(unrelated)).isEmpty();
    assertThatThrownBy(() -> service.capabilities(unrelated, environment))
        .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    verify(client, never()).query(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void preparedSelectionsExcludeDisabledOrExpiredCredentialsAndRequirePreparationAfterChangingConnection() {
    var request = new com.porto.ciops.coa.pop.driftlens.credential.dto.CredentialRequest(
        "Platform", "DYNATRACE", "PLATFORM_TOKEN", "test-platform-token-value", true, null);
    UUID credential = credentials.save(access, null, request);
    service.configure(access, environment, "https://test.apps.dynatrace.com", credential);
    assertThat(environments.environments(access).getFirst()).containsEntry("kubernetes_ready", false);
    repository.saveCatalog(tenant, environment, repository.connection(tenant, environment).orElseThrow(),
        Map.of("clusters", List.of(Map.of("uid", "cluster"))));
    credentials.save(access, credential, new com.porto.ciops.coa.pop.driftlens.credential.dto.CredentialRequest(
        "Platform", "DYNATRACE", "PLATFORM_TOKEN", null, false, null));
    assertThat(service.capabilities(access, environment)).containsEntry("prepared", false);
    assertThat(environments.environments(access).getFirst()).containsEntry("kubernetes_ready", false);
    assertThatThrownBy(() -> collections.enqueue(access, definition, "FULL_SYNC", null))
        .isInstanceOf(IllegalArgumentException.class);
    credentials.save(access, credential, new com.porto.ciops.coa.pop.driftlens.credential.dto.CredentialRequest(
        "Platform", "DYNATRACE", "PLATFORM_TOKEN", null, true, Instant.now().minusSeconds(60)));
    assertThat(environments.environments(access).getFirst()).containsEntry("kubernetes_ready", false);
    UUID replacement = credentials.save(access, null,
        new com.porto.ciops.coa.pop.driftlens.credential.dto.CredentialRequest(
            "Platform substituta", "DYNATRACE", "PLATFORM_TOKEN", "test-replacement-platform-token", true, null));
    service.configure(access, environment, "https://test.apps.dynatrace.com", replacement);
    assertThat(repository.catalog(tenant, environment)).isEqualTo(Json.read("{}"));
    assertThat(service.capabilities(access, environment)).containsEntry("prepared", false);
    verify(client, never()).query(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void savesAndReopensAnAnalysisWithoutContactingTheProviderAgain() {
    execute();
    clearInvocations(client);
    collections.save(access, definition, environment,
        com.porto.ciops.coa.pop.driftlens.shared.model.DomainType.KUBERNETES,
        Json.read("{\"clusterUid\":\"cluster\",\"lookbackSeconds\":1200}"), 300, false);
    var result = service.analysis(access, execution);
    assertThat(result.get("status")).isEqualTo("COMPLETED");
    assertThat(result.get("scope")).isNotNull();
    assertThat(((tools.jackson.databind.JsonNode) result.get("scope")).path("from").asText())
        .isEqualTo(from.toString());
    assertThat(service.part(access, execution, "health").path("state").asText())
        .isEqualTo("ATTENTION");
    var history = service.analyses(access, environment, null, 25).items();
    assertThat(history).hasSize(1);
    var summary = (tools.jackson.databind.JsonNode) history.getFirst().get("health");
    assertThat(summary.has("tracks")).isFalse();
    assertThat(summary.path("state").asText()).isEqualTo("ATTENTION");
    verifyNoInteractions(client);
  }

  @Test
  void filtersAndPaginatesTheImmutableEventSnapshot() {
    execute();
    var first = service.entries(access, execution, "events", "", "", "", "", 0, 1);
    assertThat((List<?>) first.get("items")).hasSize(1);
    assertThat(first.get("nextCursor")).isEqualTo(1);
    var second = service.entries(access, execution, "events", "", "", "", "", 1, 1);
    assertThat((List<?>) second.get("items")).hasSize(1);
    assertThat(second.get("nextCursor")).isEqualTo(0);
    assertThat(
            (List<?>)
                service.entries(access, execution, "events", "", "%", "", "", 0, 25).get("items"))
        .hasSize(1);
    assertThat(
            (List<?>)
                service
                    .entries(access, execution, "events", "prod", "", "", "", 0, 25)
                    .get("items"))
        .hasSize(1);
  }

  @Test
  void retainsEvidenceWhenOneSourceFails() {
    when(client.query(any(), startsWith("fetch events"), any(), any(), any(), any()))
        .thenThrow(new PlatformQueryException("PLATFORM_HTTP_403"));
    execute();
    assertThat(service.analysis(access, execution).get("status")).isEqualTo("PARTIALLY_COMPLETED");
    assertThat(service.part(access, execution, "health").path("state").asText())
        .isEqualTo("INCONCLUSIVE");
  }

  @Test
  void manyPodsDoNotHideHundredsOfWorkloadsAndTheirFailure() {
    var topology = Json.MAPPER.createArrayNode();
    topology.add(
        Json.read(
            "{\"id\":\"cluster\",\"type\":\"K8S_CLUSTER\",\"k8s.cluster.uid\":\"cluster\",\"name\":\"cluster\"}"));
    var pods = Json.MAPPER.createArrayNode();
    var metrics = Json.MAPPER.createArrayNode();
    for (int i = 0; i < 350; i++) {
      topology.add(
          Json.read(
              Json.write(
                  Map.of(
                      "id",
                      "workload-" + i,
                      "uid",
                      "uid-" + i,
                      "type",
                      "K8S_DEPLOYMENT",
                      "k8s.cluster.uid",
                      "cluster",
                      "k8s.namespace.name",
                      "prod",
                      "name",
                      "api-" + i,
                      "desired",
                      1,
                      "ready",
                      1))));
      metrics.add(
          Json.read(
              Json.write(
                  Map.of(
                      "timeframe",
                      Map.of("start", from.toString()),
                      "interval",
                      60000000000L,
                      "value",
                      Collections.nCopies(10, 1),
                      "k8s.namespace.name",
                      "prod",
                      "k8s.workload.name",
                      "api-" + i,
                      "k8s.workload.kind",
                      "deployment",
                      "pod_condition",
                      i == 349 ? "NotReady" : "Ready",
                      "pod_phase",
                      "Running"))));
    }
    for (int i = 0; i < 5001; i++)
      pods.add(
          Json.read(
              Json.write(
                  Map.of(
                      "id",
                      "pod-" + i,
                      "uid",
                      "pod-uid-" + i,
                      "type",
                      "K8S_POD",
                      "k8s.cluster.uid",
                      "cluster",
                      "k8s.namespace.name",
                      "prod",
                      "name",
                      "pod-" + i))));
    when(client.query(any(), startsWith("smartscapeNodes {"), any(), any(), any(), any()))
        .thenReturn(new PlatformQueryResult(topology, false, 1024));
    when(client.query(any(), startsWith("smartscapeNodes K8S_POD"), any(), any(), any(), any()))
        .thenReturn(new PlatformQueryResult(pods, false, 1024));
    when(client.query(any(), contains("value=sum(dt.kubernetes.pods"), any(), any(), any(), any()))
        .thenReturn(new PlatformQueryResult(metrics, false, 1024));
    execute();
    var health = service.part(access, execution, "health");
    assertThat(health.path("totalWorkloads").asInt()).isEqualTo(350);
    assertThat(health.path("affectedWorkloads").asInt()).isEqualTo(1);
    assertThat(health.path("state").asText()).isEqualTo("DEGRADED");
    assertThat(health.path("tracks").size()).isEqualTo(351);
    assertThat(service.analysis(access, execution).get("status")).isEqualTo("PARTIALLY_COMPLETED");
    assertThat(
            (List<?>)
                service
                    .entries(access, execution, "resources", "prod", "", "DEPLOYMENT", "", 0, 100)
                    .get("items"))
        .hasSize(100);
  }

  @Test
  void isolatesBothTenantAndEnvironmentForEveryRead() {
    execute();
    var noEnvironment = new AccessScope(tenant, List.of(), "reader");
    var otherTenant = new AccessScope(UUID.randomUUID(), List.of(environment), "reader");
    assertThatThrownBy(() -> service.analysis(noEnvironment, execution))
        .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    assertThatThrownBy(() -> service.analysis(otherTenant, execution))
        .isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
    assertThat(service.analyses(noEnvironment, null, null, 25).items()).isEmpty();
  }

  @Test
  void cancellationPreventsTheFinalSnapshotFromBeingCommitted() {
    queue.submit(
        new CollectionSubmission(
            execution, tenant, definition, "FULL_SYNC", null, Json.read(Json.write(scope))));
    executions.claim();
    executions.requestCancellation(tenant, execution);
    assertThatThrownBy(
            () ->
                snapshots.save(
                    tenant,
                    execution,
                    scope,
                    new Snapshot(List.of(), List.of(), List.of(), List.of(), null, from)))
        .isInstanceOf(CollectionCancelledException.class);
    assertThatThrownBy(() -> repository.snapshot(tenant, execution))
        .isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
  }

  @Test
  void standardCollectorSchedulesWithoutDuplicatesAndManualRunsUseTheSameWindow() {
    var config = Json.read("{\"clusterUid\":\"cluster\",\"lookbackSeconds\":600,\"events\":true,\"stability\":false}");
    collections.save(access, definition, environment,
        com.porto.ciops.coa.pop.driftlens.shared.model.DomainType.KUBERNETES, config, 300, true);
    scheduler.enqueueDue();
    jdbc.sql("UPDATE pop_driftlens_svc.collection_definition SET next_run_at=now()-interval '1 minute' WHERE id=:id")
        .param("id", definition).update();
    scheduler.enqueueDue();
    var queued = jdbc.sql("SELECT id FROM pop_driftlens_svc.collection_execution WHERE collection_id=:id")
        .param("id", definition).query(UUID.class).list();
    assertThat(queued).hasSize(1);
    var scheduledScope = repository.executionScope(tenant, queued.getFirst());
    assertThat(scheduledScope.path("clusterUid").asText()).isEqualTo("cluster");
    assertThat(Duration.between(Instant.parse(scheduledScope.path("from").asText()),
        Instant.parse(scheduledScope.path("to").asText())).toSeconds()).isEqualTo(600);
    collections.cancel(access, queued.getFirst());
    UUID manual = collections.enqueue(access, definition, "FULL_SYNC", null);
    assertThat(repository.executionScope(tenant, manual).path("clusterUid").asText()).isEqualTo("cluster");
    collections.cancel(access, manual);
    collections.save(access, definition, environment,
        com.porto.ciops.coa.pop.driftlens.shared.model.DomainType.KUBERNETES, config, 300, false);
    scheduler.enqueueDue();
    assertThat(jdbc.sql("SELECT count(*) FROM pop_driftlens_svc.collection_execution WHERE collection_id=:id")
        .param("id", definition).query(Long.class).single()).isEqualTo(2);
    assertThat(jdbc.sql("SELECT count(*) FROM pg_constraint WHERE conname='kubernetes_on_demand'")
        .query(Long.class).single()).isZero();
  }

  @Test
  void listsLatestCollectionsFirstAndPaginatesByTimeAndId() {
    var ids = new ArrayList<UUID>();
    for (int i = 0; i < 3; i++) {
      UUID id = collections.enqueue(access, definition, "FULL_SYNC", null);
      jdbc.sql("UPDATE pop_driftlens_svc.collection_execution SET requested_at=:at WHERE id=:id")
          .param("at", java.sql.Timestamp.from(from.plusSeconds(i * 60L))).param("id", id).update();
      collections.cancel(access, id);
      ids.add(id);
    }
    var first = service.analyses(access, environment, null, 2);
    assertThat(first.items()).extracting(row -> row.get("id")).containsExactly(ids.get(2), ids.get(1));
    var second = service.analyses(access, environment, first.nextCursor(), 2);
    assertThat(second.items()).extracting(row -> row.get("id")).containsExactly(ids.getFirst());
    assertThat(second.nextCursor()).isNull();
    verifyNoInteractions(client);
  }
}
