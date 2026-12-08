package com.porto.ciops.coa.pop.driftlens.provider.connector;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.host.collector.HostCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.monitoring.collector.MonitoringCollector;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client.*;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import org.junit.jupiter.api.Test;
import java.util.List;

class ProviderCollectionCatalogTest {
    private final ProviderCollectionCatalog catalog = new ProviderCollectionCatalog(List.of(
            new HostCollector(mock(DynatraceClient.class), mock(OwnershipDirectoryClient.class)),
            new MonitoringCollector(mock(SettingsReader.class))));

    @Test
    void advertisesOnlyInstalledDomainsAndTheirActualParameters() {
        var capabilities = catalog.capabilities("DYNATRACE");
        assertThat(capabilities).extracting(c -> c.domain()).containsExactly(DomainType.HOST, DomainType.MONITORING_CONFIGURATION, DomainType.KUBERNETES);
        assertThat(capabilities.getFirst().configurationFields()).extracting(f -> f.key()).containsExactly("from", "ownershipEnabled");
        assertThat(catalog.capabilities("DATADOG")).isEmpty();
    }

    @Test
    void rejectsUnsupportedProviderOrDomain() {
        assertThatIllegalArgumentException().isThrownBy(() -> catalog.validate("DATADOG", DomainType.HOST, Json.read("{}")));
        assertThatIllegalArgumentException().isThrownBy(() -> catalog.validate("DYNATRACE", DomainType.TAG, Json.read("{}")));
    }

    @Test
    void validatesRequiredMonitoringSchemasBeforeSaving() {
        assertThatIllegalArgumentException().isThrownBy(() -> catalog.validate("DYNATRACE", DomainType.MONITORING_CONFIGURATION, Json.read("{}")));
        assertThatIllegalArgumentException().isThrownBy(() -> catalog.validate("DYNATRACE", DomainType.MONITORING_CONFIGURATION, Json.read("{\"schemas\":[]}")));
        assertThatIllegalArgumentException().isThrownBy(() -> catalog.validate("DYNATRACE", DomainType.MONITORING_CONFIGURATION, Json.read("{\"schemas\":[\"../invalid\"]}")));
        assertThatCode(() -> catalog.validate("DYNATRACE", DomainType.MONITORING_CONFIGURATION, Json.read("{\"schemas\":[\"builtin:host.monitoring\"]}"))).doesNotThrowAnyException();
    }

    @Test
    void validatesBooleanFieldsAndPreservesUnmanagedConfiguration() {
        assertThatIllegalArgumentException().isThrownBy(() -> catalog.validate("DYNATRACE", DomainType.HOST, Json.read("{\"ownershipEnabled\":\"false\"}")));
        assertThatCode(() -> catalog.validate("DYNATRACE", DomainType.HOST, Json.read("{\"from\":\"now-1d\",\"ownershipEnabled\":false,\"requiredTags\":[]}"))).doesNotThrowAnyException();
    }
}
