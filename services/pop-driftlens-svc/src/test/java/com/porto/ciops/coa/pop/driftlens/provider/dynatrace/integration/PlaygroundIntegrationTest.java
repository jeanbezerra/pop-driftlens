package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.integration;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionService;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionWorker;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.support.configuration.TestAuthenticationConfiguration;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.*;

import java.nio.file.*;
import java.util.*;

@SpringBootTest(
        properties = {
            "spring.quartz.auto-startup=false",
            "logging.level.root=WARN",
            "logging.level.org.springframework=WARN",
            "driftlens.raw-directory=target/playground-raw"
        })
@Import(TestAuthenticationConfiguration.class)
@EnabledIfEnvironmentVariable(named = "RUN_PLAYGROUND_TESTS", matches = "true")
class PlaygroundIntegrationTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.configure(registry);
    }

    @Autowired CollectionService collections;

    @Autowired CollectionWorker worker;

    @Autowired JdbcClient db;

    @Value("${DYNATRACE_BASE_URL}")
    String origin;

    @Test
    void allAvailableDomainsRunThroughStagingAndTemporalPersistence() throws Exception {
        UUID tenant = UUID.randomUUID(), environment = UUID.randomUUID();
        var access = new AccessScope(tenant, List.of(environment), "playground-integration");
        db.sql("INSERT INTO pop_driftlens_svc.tenant(id,name) VALUES (?,'Playground integration')")
                .param(tenant)
                .update();
        db.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.provider_environment(id,tenant_id,provider_id,name,base_url,secret_ref)"
                            + " VALUES (?,?,'DYNATRACE','playground',?,'env:DYNATRACE_API_TOKEN')")
                .params(environment, tenant, origin)
                .update();
        var results = new ArrayList<Map<String, Object>>();
        for (var domain : DomainType.values()) {
            UUID collection =
                    collections.save(
                            access,
                            null,
                            environment,
                            domain,
                            domain == DomainType.MONITORING_CONFIGURATION
                                    ? Json.read(
                                            "{\"schemas\":[\"builtin:anomaly-detection.infrastructure-hosts\"]}")
                                    : Json.read("{}"),
                            720,
                            false);
            UUID execution = collections.enqueue(access, collection, "FULL_SYNC", null);
            worker.next();
            var result = collections.execution(access, execution);
            if (domain != DomainType.HOST && domain != DomainType.SERVICE)
                assertThat(result.get("error_code")).isEqualTo("PROVIDER_AUTHORIZATION");
            else assertThat(result.get("status")).as(domain.name()).isEqualTo("COMPLETED");
            results.add(
                    Map.of(
                            "domain",
                            domain.name(),
                            "status",
                            result.get("status"),
                            "processed",
                            result.get("processed"),
                            "pages",
                            result.get("pages")));
        }
        Files.writeString(
                Path.of("../../docs/playground-integration-results.json"),
                Json.write(Map.of("origin", origin, "results", results)) + "\n");
    }
}
