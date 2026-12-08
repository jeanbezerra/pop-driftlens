package com.porto.ciops.coa.pop.driftlens.provider.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentRuleInitializer;
import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderConnector;
import com.porto.ciops.coa.pop.driftlens.provider.connector.ProviderCollectionCatalog;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.provider.repository.EnvironmentRepository;
import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import org.junit.jupiter.api.Test;

import java.util.*;

class EnvironmentServiceTest {
    @Test
    void catalogMarksOnlyProvidersWithInstalledCollectorsAsSupported() {
        var repository = mock(EnvironmentRepository.class);
        List<Map<String, Object>> catalog = List.of(
                Map.of("id", "DYNATRACE", "name", "Dynatrace"),
                Map.of("id", "DATADOG", "name", "Datadog"),
                Map.of("id", "NEW_RELIC", "name", "New Relic"));
        when(repository.findProviders()).thenReturn(catalog);
        var connector = mock(ProviderConnector.class);
        when(connector.provider()).thenReturn("DYNATRACE");
        when(connector.domain()).thenReturn(DomainType.HOST);
        var service = new EnvironmentService(repository, mock(DestinationPolicy.class),
                mock(AssessmentRuleInitializer.class), mock(AdministrativeAuditService.class),
                new ProviderCollectionCatalog(List.of(connector)), mock(com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService.class));

        var providers = service.providers();

        assertThat(providers).hasSize(3);
        assertThat(providers.get(0)).containsEntry("id", "DYNATRACE")
                .containsEntry("collectionSupported", true);
        assertThat(providers.get(1)).containsEntry("id", "DATADOG")
                .containsEntry("collectionSupported", false);
        assertThat(providers.get(2)).containsEntry("name", "New Relic")
                .containsEntry("collectionSupported", false);
        assertThat(catalog.get(0)).doesNotContainKey("collectionSupported");
    }
}
