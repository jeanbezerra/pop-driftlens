package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.contract;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.activegate.collector.ActiveGateCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.alerting.collector.AlertingCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.DynatraceClient;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.OwnershipDirectoryClient;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.SettingsReader;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.host.collector.HostCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.managementzone.collector.ManagementZoneCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.monitoring.collector.MonitoringCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.ownership.collector.OwnershipCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.service.collector.ServiceCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.slo.collector.SloCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.tag.collector.TagCollector;
import com.porto.ciops.coa.pop.driftlens.provider.exception.ProviderException;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.junit.jupiter.api.Test;

import java.util.*;

class CollectorContractTest {

    DynatraceClient client = mock(DynatraceClient.class);

    CollectionContext context =
            new CollectionContext(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "https://example.live.dynatrace.com",
                    "env:TOKEN",
                    Json.read("{\"schemas\":[\"builtin:host.monitoring\"]}"));

    @Test
    void nineSpecializedCollectorsRespectDistinctContracts() {
        when(client.get(any(), anyString(), anyMap()))
                .thenAnswer(
                        invocation -> {
                            String path = invocation.getArgument(1);
                            Map<String, String> query = invocation.getArgument(2);
                            if (path.startsWith("/api/v2/settings/schemas/"))
                                return Json.read(
                                        "{\"schemaId\":\""
                                                + path.substring(path.lastIndexOf('/') + 1)
                                                + "\",\"properties\":{\"sensitiveCustomField\":{\"type\":\"secret\"}}}");
                            if (path.equals("/api/v2/settings/objects"))
                                return Json.read(
                                        "{\"items\":[{\"objectId\":\"object-"
                                                + query.get("schemaIds")
                                                + "\",\"schemaId\":\""
                                                + query.get("schemaIds")
                                                + "\",\"schemaVersion\":\"1.0.0\",\"scope\":\"environment\",\"modified\":1000,\"value\":{\"name\":\"test\",\"sensitiveCustomField\":\"must-not-store\"}}]}");
                            if (path.equals("/api/v2/activeGates"))
                                return Json.read(
                                        "{\"activeGates\":[{\"id\":\"ag-1\",\"hostname\":\"gateway\",\"version\":\"1.2.3\",\"offlineSince\":1}]}");
                            return Json.read(
                                    "{\"entities\":[{\"entityId\":\"HOST-1\",\"displayName\":\"test\",\"tags\":[{\"context\":\"CONTEXTLESS\",\"key\":\"team\",\"value\":\"a\"}],\"fromRelationships\":{\"isInstanceOf\":[{\"id\":\"HOST_GROUP-1\",\"type\":\"HOST_GROUP\"}]}}]}");
                        });
        var settings = new SettingsReader(client);
        List<ProviderConnector> collectors =
                List.of(
                        new HostCollector(
                                client, new OwnershipDirectoryClient(new SettingsReader(client))),
                        new ServiceCollector(
                                client, new OwnershipDirectoryClient(new SettingsReader(client))),
                        new MonitoringCollector(settings),
                        new ManagementZoneCollector(settings),
                        new TagCollector(settings, client),
                        new OwnershipCollector(settings),
                        new SloCollector(settings),
                        new ActiveGateCollector(client),
                        new AlertingCollector(settings));
        assertThat(collectors.stream().map(ProviderConnector::domain).distinct()).hasSize(9);
        for (var collector : collectors) {
            var pages = new ArrayList<ProviderPage>();
            collector.collect(context, pages::add);
            assertThat(pages).isNotEmpty();
            assertThat(pages.stream().flatMap(p -> p.observations().stream()).toList())
                    .isNotEmpty();
            assertThat(Json.write(pages)).doesNotContain("must-not-store");
        }
    }

    @Test
    void nextPageUsesOnlyCursorAndPageFailureIsNotEmptySuccess() {
        when(client.get(any(), eq("/api/v2/entities"), anyMap()))
                .thenReturn(
                        Json.read("{\"entities\":[],\"nextPageKey\":\"cursor\"}"),
                        Json.read("{\"entities\":[]}"));
        var pages = new ArrayList<ProviderPage>();
        new HostCollector(client, new OwnershipDirectoryClient(new SettingsReader(client)))
                .collect(context, pages::add);
        verify(client).get(context, "/api/v2/entities", Map.of("nextPageKey", "cursor"));
        assertThat(pages).hasSize(2);
        when(client.get(any(), eq("/api/v2/entities"), anyMap()))
                .thenReturn(Json.read("{\"error\":{}}"));
        assertThatThrownBy(
                        () ->
                                new HostCollector(
                                                client,
                                                new OwnershipDirectoryClient(
                                                        new SettingsReader(client)))
                                        .collect(context, pages::add))
                .isInstanceOf(ProviderException.class);
    }

    @Test
    void repeatedCursorIsRejected() {
        when(client.get(any(), anyString(), anyMap()))
                .thenReturn(Json.read("{\"entities\":[],\"nextPageKey\":\"same\"}"));
        assertThatThrownBy(
                        () ->
                                new ServiceCollector(
                                                client,
                                                new OwnershipDirectoryClient(
                                                        new SettingsReader(client)))
                                        .collect(context, p -> {}))
                .hasMessage("REPEATED_CURSOR");
    }
}
