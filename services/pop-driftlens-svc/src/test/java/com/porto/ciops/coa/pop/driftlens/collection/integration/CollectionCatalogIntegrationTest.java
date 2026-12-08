package com.porto.ciops.coa.pop.driftlens.collection.integration;

import static org.assertj.core.api.Assertions.*;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionFilter;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionQueryService;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.support.configuration.TestAuthenticationConfiguration;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@SpringBootTest(properties = {"spring.quartz.auto-startup=false", "logging.level.root=WARN",
        "logging.level.org.springframework=WARN", "driftlens.auth.directory=target/collection-catalog-test-security"})
@Import(TestAuthenticationConfiguration.class)
@Transactional
class CollectionCatalogIntegrationTest {
    @Autowired JdbcClient jdbc;
    @Autowired CollectionQueryService queries;
    private UUID tenant, environment, otherEnvironment, host, service, datadog, latestExecution;
    private AccessScope scope;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) { PostgresTestDatabase.configure(registry); }

    @BeforeEach
    void seedIsolatedTenant() {
        tenant = UUID.randomUUID(); environment = UUID.randomUUID(); otherEnvironment = UUID.randomUUID();
        host = UUID.randomUUID(); service = UUID.randomUUID(); datadog = UUID.randomUUID();
        jdbc.sql("INSERT INTO pop_driftlens_svc.tenant(id,name) VALUES (:id,'catalog-test')").param("id",tenant).update();
        addEnvironment(environment,"DYNATRACE","Produção 100%");
        addEnvironment(otherEnvironment,"DATADOG","Homologação");
        addCollection(host,environment,"HOST",false);
        addCollection(service,environment,"SERVICE",true);
        addCollection(datadog,otherEnvironment,"HOST",true);
        UUID previous = UUID.randomUUID(); latestExecution = UUID.randomUUID();
        addExecution(previous,host,"FAILED","2026-01-01T00:00:00Z",0,false);
        addExecution(latestExecution,host,"COMPLETED","2026-02-01T00:00:00Z",42,true);
        scope = new AccessScope(tenant,List.of(environment,otherEnvironment),"reader");
    }

    private void addEnvironment(UUID id, String provider, String name) {
        jdbc.sql("INSERT INTO pop_driftlens_svc.provider_environment(id,tenant_id,provider_id,name,base_url,secret_ref) VALUES (:id,:tenant,:provider,:name,'https://example.test','env:TEST_TOKEN')")
                .param("id",id).param("tenant",tenant).param("provider",provider).param("name",name).update();
    }
    private void addCollection(UUID id, UUID env, String domain, boolean enabled) {
        jdbc.sql("INSERT INTO pop_driftlens_svc.collection_definition(id,tenant_id,environment_id,domain,enabled) VALUES (:id,:tenant,:env,:domain,:enabled)")
                .param("id",id).param("tenant",tenant).param("env",env).param("domain",domain).param("enabled",enabled).update();
    }
    private void addExecution(UUID id, UUID collection, String status, String at, int processed, boolean complete) {
        jdbc.sql("INSERT INTO pop_driftlens_svc.collection_execution(id,tenant_id,collection_id,mode,status,requested_at,config_snapshot,processed,pages,complete) VALUES (:id,:tenant,:collection,'FULL_SYNC',:status,CAST(:at AS timestamptz),'{}'::jsonb,:processed,1,:complete)")
                .param("id",id).param("tenant",tenant).param("collection",collection).param("status",status)
                .param("at",at).param("processed",processed).param("complete",complete).update();
    }

    @Test
    void combinesServerFiltersAndReturnsTheLatestExecutionByTime() {
        var filter = new CollectionFilter(environment,"DYNATRACE",DomainType.HOST,false,"100%","COMPLETED");
        var page = queries.collections(scope,filter,null,25);
        assertThat(page.items()).hasSize(1);
        assertThat(page.items().getFirst()).containsEntry("id",host).containsEntry("environment_name","Produção 100%")
                .containsEntry("last_execution_id",latestExecution).containsEntry("last_processed",42)
                .containsEntry("last_complete",true).containsEntry("in_flight",false);
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void filtersNeverRunAndPagesWithoutDuplicates() {
        var filter = new CollectionFilter(null,null,null,true,null,"NEVER_RUN");
        var first = queries.collections(scope,filter,null,1);
        assertThat(first.items()).hasSize(1);
        assertThat(first.nextCursor()).isNotNull();
        var second = queries.collections(scope,filter,first.nextCursor(),1);
        assertThat(second.items()).hasSize(1);
        assertThat(second.nextCursor()).isNull();
        assertThat(first.items().getFirst().get("id")).isNotEqualTo(second.items().getFirst().get("id"));
        assertThat(List.of(first.items().getFirst().get("id"),second.items().getFirst().get("id"))).containsExactlyInAnyOrder(service,datadog);
    }

    @Test
    void enforcesTenantAndEnvironmentIsolationForEveryPage() {
        var restricted = new AccessScope(tenant,List.of(environment),"reader");
        assertThat(queries.collections(restricted,CollectionFilter.empty(),null,100).items()).hasSize(2);
        assertThat(queries.collections(new AccessScope(UUID.randomUUID(),List.of(environment),"reader"),CollectionFilter.empty(),null,100).items()).isEmpty();
        var filter = new CollectionFilter(otherEnvironment,null,null,null,null,null);
        assertThatThrownBy(() -> queries.collections(restricted,filter,null,25)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }
}
