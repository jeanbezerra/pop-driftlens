package com.porto.ciops.coa.pop.driftlens.collection.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.collection.model.*;
import com.porto.ciops.coa.pop.driftlens.collection.queue.ExecutionQueue;
import com.porto.ciops.coa.pop.driftlens.collection.repository.*;
import com.porto.ciops.coa.pop.driftlens.kubernetes.service.KubernetesCollectionService;
import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderCollectionCatalog;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class KubernetesCollectionSchedulingTest {
  final UUID tenant = UUID.randomUUID(), environment = UUID.randomUUID(), collection = UUID.randomUUID();
  final AccessScope access = new AccessScope(tenant, List.of(environment), "operator");
  final CollectionDefinitionRepository definitions = mock(CollectionDefinitionRepository.class);
  final CollectionExecutionRepository executions = mock(CollectionExecutionRepository.class);
  final ExecutionQueue queue = mock(ExecutionQueue.class);
  final KubernetesCollectionService kubernetes = mock(KubernetesCollectionService.class);
  final PayloadNormalizer normalizer = new PayloadNormalizer();
  final ProviderCollectionCatalog catalog = new ProviderCollectionCatalog(List.of());
  final CollectionService service = new CollectionService(definitions, executions, queue, normalizer,
      mock(AdministrativeAuditService.class), catalog, kubernetes);
  final tools.jackson.databind.JsonNode config = Json.read("""
      {"clusterUid":"cluster","namespaces":["prod"],"lookbackSeconds":1800,"events":true,"stability":false}
      """);

  Map<String, Object> definition() {
    return Map.of("id", collection, "tenant_id", tenant, "environment_id", environment,
        "domain", "KUBERNETES", "config", Json.write(config), "enabled", true);
  }

  @Test
  void canPauseACollectorEvenWhenItsConnectionNeedsRediscovery() {
    when(definitions.environmentProvider(tenant, environment)).thenReturn("DYNATRACE");
    when(definitions.find(tenant, collection)).thenReturn(definition());
    service.save(access, collection, environment, DomainType.KUBERNETES, config, 300, false);
    verify(definitions).update(tenant, collection, config, 300, false);
    verifyNoInteractions(kubernetes);
  }

  @Test
  void savesAndEnablesKubernetesThroughTheStandardCollector() {
    when(definitions.environmentProvider(tenant, environment)).thenReturn("DYNATRACE");
    UUID id = service.save(access, null, environment, DomainType.KUBERNETES, config, 300, true);
    verify(kubernetes).validate(access, environment, config);
    verify(definitions).insert(id, tenant, environment, DomainType.KUBERNETES, config, 300, true);
    verifyNoInteractions(queue);
  }

  @Test
  void manualAndQuartzSubmissionsFreezeTheSameRelativeSettings() {
    when(definitions.find(tenant, collection)).thenReturn(definition());
    when(definitions.lockDue()).thenReturn(List.of(definition()));
    Instant before = Instant.now();
    service.enqueue(access, collection, "FULL_SYNC", null);
    new CollectionScheduler(definitions, executions, mock(CollectionStagingRepository.class), queue).enqueueDue();
    var captor = ArgumentCaptor.forClass(CollectionSubmission.class);
    verify(queue, times(2)).submit(captor.capture());
    for (var submission : captor.getAllValues()) {
      var scope = submission.config();
      Instant to = Instant.parse(scope.path("to").asText());
      assertThat(to).isBetween(before, Instant.now());
      assertThat(Duration.between(Instant.parse(scope.path("from").asText()), to).toSeconds()).isEqualTo(1800);
      assertThat(scope.path("environmentId").asText()).isEqualTo(environment.toString());
      assertThat(scope.path("clusterUid").asText()).isEqualTo("cluster");
      assertThat(scope.path("namespaces").get(0).asText()).isEqualTo("prod");
      assertThat(scope.path("stability").asBoolean()).isFalse();
      assertThat(submission.mode()).isEqualTo("FULL_SYNC");
      assertThat(submission.collection()).isEqualTo(collection);
    }
    assertThat(config.has("from")).isFalse();
    verify(definitions).advanceNextRun(collection);
  }

  @Test
  void eachExecutionAdvancesItsWindowWithoutChangingPreviousSnapshots() {
    Instant now = Instant.parse("2026-12-01T12:00:00Z");
    var first = CollectionConfiguration.snapshot("KUBERNETES", environment, config, now);
    var second = CollectionConfiguration.snapshot("KUBERNETES", environment, config, now.plusSeconds(300));
    assertThat(first.path("to").asText()).isEqualTo(now.toString());
    assertThat(second.path("from").asText()).isEqualTo(now.minusSeconds(1500).toString());
    assertThat(first.path("from").asText()).isEqualTo(now.minusSeconds(1800).toString());
  }

  @Test
  void completedKubernetesRetriesCollectFreshDataAndNeverReplayInventoryStaging() {
    UUID previous = UUID.randomUUID();
    when(executions.findDetails(tenant, previous)).thenReturn(Map.of("collection_id", collection,
        "environment_id", environment, "domain", "KUBERNETES", "status", "COMPLETED", "complete", true));
    when(definitions.find(tenant, collection)).thenReturn(definition());
    service.retry(access, previous);
    var captor = ArgumentCaptor.forClass(CollectionSubmission.class);
    verify(queue).submit(captor.capture());
    assertThat(captor.getValue().mode()).isEqualTo("FULL_SYNC");
    assertThat(captor.getValue().parent()).isEqualTo(previous);
    verify(executions, never()).protectReplaySource(any());
    assertThatIllegalArgumentException().isThrownBy(() -> service.enqueue(access, collection, "REPROCESSING", previous));
    assertThatIllegalArgumentException().isThrownBy(() -> service.enqueue(access, collection, "RECONCILIATION", null));
  }

  @Test
  void catalogExposesParametersAndRejectsAbsoluteDatesAndInvalidWindows() {
    var capability = catalog.capabilities("DYNATRACE").getFirst();
    assertThat(capability.syncModes()).containsExactly("FULL_SYNC");
    assertThat(capability.configurationFields()).extracting(f -> f.key())
        .containsExactly("clusterUid", "namespaces", "lookbackSeconds", "events", "stability");
    for (String invalid : List.of("{}", "{\"clusterUid\":\"cluster\",\"from\":\"2026-12-01\"}",
        "{\"clusterUid\":\"cluster\",\"lookbackSeconds\":299}", "{\"clusterUid\":\"cluster\",\"lookbackSeconds\":86401}",
        "{\"clusterUid\":\"cluster\",\"lookbackSeconds\":300.5}", "{\"clusterUid\":\"cluster\",\"events\":\"true\"}",
        "{\"clusterUid\":\"cluster\",\"namespaces\":[\"bad/name\"]}"))
      assertThatIllegalArgumentException().isThrownBy(() -> catalog.validate("DYNATRACE", DomainType.KUBERNETES, Json.read(invalid)));
  }
}
