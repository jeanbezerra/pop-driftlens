package com.porto.ciops.coa.pop.driftlens.temporalversioning.integration;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.assessment.job.AssessmentOutboxJob;
import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentEvaluationService;
import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentQueryService;
import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentRuleService;
import com.porto.ciops.coa.pop.driftlens.collection.configuration.AutowiringQuartzJobFactory;
import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.collection.job.CollectionExecutionJob;
import com.porto.ciops.coa.pop.driftlens.collection.job.CollectionMaintenanceJob;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionExecutionService;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionScheduler;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionService;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionWorker;
import com.porto.ciops.coa.pop.driftlens.inventory.service.InventoryQueryService;
import com.porto.ciops.coa.pop.driftlens.normalization.model.NormalizationPolicy;
import com.porto.ciops.coa.pop.driftlens.normalization.service.NormalizationPolicyService;
import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.host.collector.HostCollector;
import com.porto.ciops.coa.pop.driftlens.provider.exception.ProviderException;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderLink;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;
import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderPage;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.exception.StaleObservationException;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;
import com.porto.ciops.coa.pop.driftlens.support.configuration.TestAuthenticationConfiguration;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;
import com.porto.ciops.coa.pop.driftlens.temporalversioning.service.TemporalVersioningService;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

@org.springframework.context.annotation.Import(TestAuthenticationConfiguration.class)
@SpringBootTest(
        properties = {
            "spring.quartz.auto-startup=false",
            "driftlens.raw-directory=target/raw-tests",
            "logging.level.root=WARN",
            "logging.level.org.springframework=WARN"
        })
class TemporalPlatformTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.configure(registry);
    }

    @Autowired AutowiringQuartzJobFactory quartzJobFactory;
    @Autowired AssessmentEvaluationService evaluations;
    @Autowired AssessmentQueryService assessmentQueries;
    @Autowired JdbcClient db;

    @Autowired TemporalVersioningService writer;

    @Autowired InventoryQueryService queries;

    @Autowired CollectionExecutionService transactions;

    @Autowired CollectionWorker worker;

    @Autowired CollectionService collections;

    @org.springframework.test.context.bean.override.mockito.MockitoBean HostCollector hostCollector;

    @Autowired org.springframework.web.context.WebApplicationContext web;

    @Autowired AssessmentRuleService assessments;

    @Autowired NormalizationPolicyService policies;

    @Autowired CollectionScheduler scheduler;

    UUID tenant, environment, collection;

    Instant t = Instant.parse("2026-12-03T00:00:00Z");

    @BeforeEach
    void seed() {
        tenant = UUID.randomUUID();
        environment = UUID.randomUUID();
        collection = UUID.randomUUID();
        db.sql("INSERT INTO pop_driftlens_svc.tenant(id,name) VALUES (?,?)")
                .params(tenant, "Test")
                .update();
        db.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.provider_environment(id,tenant_id,provider_id,name,base_url,secret_ref)"
                            + " VALUES"
                            + " (?,?,'DYNATRACE','test','https://example.live.dynatrace.com','env:TEST_TOKEN')")
                .params(environment, tenant)
                .update();
        db.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.collection_definition(id,tenant_id,environment_id,domain,enabled)"
                            + " VALUES (?,?,?,'HOST',false)")
                .params(collection, tenant, environment)
                .update();
    }

    ObservationScope scope(Instant at) {
        // Test-created executions are terminal to permit explicit concurrent batches without
        // weakening production queue uniqueness.
        UUID execution = UUID.randomUUID();
        db.sql(
                        "INSERT INTO"
                            + " pop_driftlens_svc.collection_execution(id,tenant_id,collection_id,mode,status,observed_at,config_snapshot)"
                            + " VALUES (?,?,?,'FULL_SYNC','COMPLETED',?,'{}')")
                .params(execution, tenant, collection, java.sql.Timestamp.from(at))
                .update();
        return new ObservationScope(
                tenant, "DYNATRACE", environment, collection, execution, DomainType.HOST, at);
    }

    AccessScope access() {
        return new AccessScope(tenant, List.of(environment), "test");
    }

    ProviderObservation host(String payload) {
        return new ProviderObservation("HOST-1", Json.read(payload), "v1", null, List.of());
    }

    UUID entity() {
        return db.sql(
                        "SELECT id FROM pop_driftlens_svc.entity WHERE tenant_id=? AND"
                            + " external_id='HOST-1'")
                .param(tenant)
                .query(UUID.class)
                .single();
    }

    long versions() {
        return db.sql("SELECT count(*) FROM pop_driftlens_svc.entity_version WHERE tenant_id=?")
                .param(tenant)
                .query(Long.class)
                .single();
    }

    @Test
    void firstUnchangedChangedAndReturnToPreviousState() {
        writer.apply(scope(t), List.of(host("{\"displayName\":\"A\",\"lastSeenTms\":1}")));
        writer.apply(
                scope(t.plusSeconds(1)),
                List.of(host("{\"lastSeenTms\":2,\"displayName\":\"A\"}")));
        assertThat(versions()).isEqualTo(1);
        writer.apply(scope(t.plusSeconds(2)), List.of(host("{\"displayName\":\"B\",\"count\":2}")));
        writer.apply(scope(t.plusSeconds(3)), List.of(host("{\"displayName\":\"A\"}")));
        assertThat(versions()).isEqualTo(3);
        var history = queries.versions(access(), entity(), 0, 100);
        assertThat(history.get(0).get("content_hash"))
                .isEqualTo(history.get(2).get("content_hash"));
        assertThat(queries.state(access(), entity(), t.plusSeconds(2)).get("version")).isEqualTo(2);
        assertThat(queries.state(access(), entity(), t.plusSeconds(3)).get("version")).isEqualTo(3);
        assertThat(queries.compare(access(), entity(), 1, 2, null, null).get("patch").toString())
                .contains("displayName", "count");
    }

    @Test
    void rejectsOutOfOrderAndEqualTimestampChanges() {
        writer.apply(scope(t), List.of(host("{\"x\":1}")));
        writer.apply(scope(t.plusSeconds(10)), List.of(host("{\"x\":1}")));
        assertThatThrownBy(() -> writer.apply(scope(t.plusSeconds(5)), List.of(host("{\"x\":2}"))))
                .isInstanceOf(StaleObservationException.class);
        assertThatThrownBy(() -> writer.apply(scope(t), List.of(host("{\"x\":2}"))))
                .isInstanceOf(StaleObservationException.class);
        assertThat(versions()).isEqualTo(1);
    }

    @Test
    void deletionReactivationPreservesIdentityAndReprocessingIsIdempotent() {
        var original = host("{\"x\":1}");
        writer.apply(scope(t), List.of(original));
        UUID id = entity();
        writer.confirmDeletion(scope(t.plusSeconds(1)), original);
        assertThat(queries.state(access(), id, t.plusSeconds(1)).get("deleted")).isEqualTo(true);
        var reactivation = scope(t.plusSeconds(2));
        writer.apply(reactivation, List.of(original));
        writer.apply(reactivation, List.of(original));
        assertThat(versions()).isEqualTo(3);
        assertThat(entity()).isEqualTo(id);
        assertThat(
                        db.sql(
                                        "SELECT operation FROM pop_driftlens_svc.entity_change"
                                            + " WHERE tenant_id=? ORDER BY detected_at")
                                .param(tenant)
                                .query(String.class)
                                .list())
                .containsExactly("CREATED", "DELETED", "REACTIVATED");
    }

    @Test
    void relationshipsHaveIndependentHistory() {
        var metadata = Json.read("{\"key\":\"team\",\"value\":\"A\"}");
        var linked =
                new ProviderObservation(
                        "HOST-1",
                        Json.read("{\"x\":1}"),
                        "v1",
                        null,
                        List.of(
                                new ProviderLink(
                                        "tag-1", "TAG", "TAGGED_WITH", "entities", metadata)));
        writer.apply(scope(t), List.of(linked));
        writer.apply(scope(t.plusSeconds(1)), List.of(host("{\"x\":1}")));
        assertThat(versions()).isEqualTo(1);
        assertThat(queries.relationships(access(), entity(), t, null, 100).items()).hasSize(1);
        assertThat(queries.relationships(access(), entity(), t.plusSeconds(1), null, 100).items())
                .isEmpty();
    }

    @Test
    void transactionFailureRollsBackVersionEventAndRelationship() {
        writer.apply(scope(t), List.of(host("{\"x\":1}")));
        var invalid =
                new ProviderObservation(
                        "HOST-1",
                        Json.read("{\"x\":2}"),
                        "v1",
                        null,
                        List.of(new ProviderLink("target", null, "TAG", "test", Json.read("{}"))));
        assertThatThrownBy(() -> writer.apply(scope(t.plusSeconds(1)), List.of(invalid)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(versions()).isEqualTo(1);
        assertThat(
                        db.sql(
                                        "SELECT count(*) FROM pop_driftlens_svc.entity_change WHERE"
                                            + " tenant_id=?")
                                .param(tenant)
                                .query(Long.class)
                                .single())
                .isEqualTo(1);
        assertThat(queries.entity(access(), entity()).get("version")).isEqualTo(1);
    }

    @Test
    void concurrentIdenticalObservationsCreateOnlyOneCurrentVersion() throws Exception {
        ObservationScope one = scope(t), two = scope(t);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var barrier = new CyclicBarrier(2);
            var futures =
                    List.of(
                            pool.submit(
                                    () -> {
                                        barrier.await();
                                        writer.apply(one, List.of(host("{\"x\":1}")));
                                        return true;
                                    }),
                            pool.submit(
                                    () -> {
                                        barrier.await();
                                        writer.apply(two, List.of(host("{\"x\":1}")));
                                        return true;
                                    }));
            for (var future : futures) assertThat(future.get(20, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(versions()).isEqualTo(1);
    }

    @Test
    void schemaEvolutionProducesTechnicalChangeAndTenantCannotReadOtherEnvironment() {
        writer.apply(scope(t), List.of(host("{\"x\":1}")));
        writer.apply(
                scope(t.plusSeconds(1)),
                List.of(
                        new ProviderObservation(
                                "HOST-1", Json.read("{\"x\":2}"), "v2", null, List.of())));
        assertThat(
                        db.sql(
                                        "SELECT technical FROM pop_driftlens_svc.entity_change"
                                            + " WHERE tenant_id=? ORDER BY detected_at DESC LIMIT"
                                            + " 1")
                                .param(tenant)
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThatThrownBy(
                        () ->
                                queries.entity(
                                        new AccessScope(
                                                UUID.randomUUID(), List.of(environment), "other"),
                                        entity()))
                .isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
        assertThatThrownBy(
                        () -> queries.entity(new AccessScope(tenant, List.of(), "none"), entity()))
                .isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
    }

    @Test
    void fullAbsenceMarksMissingWithoutDeletingAndCancelledPromotionDoesNotReconcile() {
        writer.apply(scope(t), List.of(host("{\"x\":1}")));
        ObservationScope next = scope(t.plusSeconds(1));
        db.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                            + " status='RUNNING',complete=true WHERE id=?")
                .param(next.execution())
                .update();
        transactions.finish(next);
        assertThat(queries.entity(access(), entity()).get("state")).isEqualTo("MISSING");
        assertThat(versions()).isEqualTo(1);
        ObservationScope cancelled = scope(t.plusSeconds(2));
        db.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                                + " status='RUNNING',cancel_requested=true WHERE id=?")
                .param(cancelled.execution())
                .update();
        assertThatThrownBy(() -> transactions.finish(cancelled))
                .isInstanceOf(CollectionCancelledException.class);
        assertThat(
                        db.sql(
                                        "SELECT missing_count FROM"
                                            + " pop_driftlens_svc.entity_observation WHERE"
                                            + " entity_id=?")
                                .param(entity())
                                .query(Integer.class)
                                .single())
                .isEqualTo(1);
        assertThatThrownBy(() -> writer.apply(scope(t), List.of(host("{\"x\":1}"))))
                .isInstanceOf(StaleObservationException.class);
    }

    @Test
    void databaseRejectsOverlappingIntervals() {
        writer.apply(scope(t), List.of(host("{\"x\":1}")));
        UUID execution = scope(t.plusSeconds(1)).execution();
        assertThatThrownBy(
                        () ->
                                db.sql(
                                                "INSERT INTO"
                                                    + " pop_driftlens_svc.entity_version(id,tenant_id,entity_id,version,payload,content_hash,valid_from,collected_at,execution_id,normalizer_version,schema_version)"
                                                    + " VALUES"
                                                    + " (?,?,?,2,'{}',?,now(),now(),?,'1','v1')")
                                        .params(
                                                UUID.randomUUID(),
                                                tenant,
                                                entity(),
                                                "0".repeat(64),
                                                execution)
                                        .update())
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void failedSecondPagePersistsStagingButDoesNotPromoteOrMarkMissing() {
        writer.apply(scope(t), List.of(host("{\"x\":1}")));
        org.mockito.Mockito.doAnswer(
                        invocation -> {
                            java.util.function.Consumer<ProviderPage> sink =
                                    invocation.getArgument(1);
                            sink.accept(
                                    new ProviderPage(
                                            "/api/v2/entities",
                                            Json.read("{\"entities\":[]}"),
                                            List.of(host("{\"x\":2}"))));
                            throw new ProviderException("PROVIDER_HTTP_503");
                        })
                .when(hostCollector)
                .collect(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.when(hostCollector.provider()).thenReturn("DYNATRACE");
        org.mockito.Mockito.when(hostCollector.domain()).thenReturn(DomainType.HOST);
        UUID execution = collections.enqueue(access(), collection, "FULL_SYNC", null);
        worker.next();
        assertThat(collections.execution(access(), execution).get("status")).isEqualTo("FAILED");
        assertThat(versions()).isEqualTo(1);
        assertThat(queries.entity(access(), entity()).get("state")).isEqualTo("ACTIVE");
        assertThat(
                        db.sql(
                                        "SELECT count(*) FROM pop_driftlens_svc.collection_staging"
                                            + " WHERE execution_id=?")
                                .param(execution)
                                .query(Long.class)
                                .single())
                .isEqualTo(1);
    }

    @Test
    void completedQueueExecutionCanBeReplayedWithoutDuplicateVersions() {
        org.mockito.Mockito.doAnswer(
                        invocation -> {
                            java.util.function.Consumer<ProviderPage> sink =
                                    invocation.getArgument(1);
                            sink.accept(
                                    new ProviderPage(
                                            "/api/v2/entities",
                                            Json.read("{\"entities\":[]}"),
                                            List.of(host("{\"x\":1}"))));
                            return null;
                        })
                .when(hostCollector)
                .collect(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.when(hostCollector.provider()).thenReturn("DYNATRACE");
        org.mockito.Mockito.when(hostCollector.domain()).thenReturn(DomainType.HOST);
        UUID execution = collections.enqueue(access(), collection, "FULL_SYNC", null);
        worker.next();
        assertThat(collections.execution(access(), execution).get("status")).isEqualTo("COMPLETED");
        UUID replay = collections.retry(access(), execution);
        worker.next();
        assertThat(collections.execution(access(), replay).get("status")).isEqualTo("COMPLETED");
        assertThat(versions()).isEqualTo(1);
    }

    @Test
    void httpSecurityAndHistoricalEndpoints() throws Exception {
        writer.apply(scope(t), List.of(host("{\"x\":1}")));
        var mvc =
                org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(web)
                        .apply(
                                org.springframework.security.test.web.servlet.setup
                                        .SecurityMockMvcConfigurers.springSecurity())
                        .build();
        mvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                "/api/v1/entities"))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isUnauthorized());
        var auth =
                org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.jwt()
                        .jwt(
                                j ->
                                        j.claim("tenant_id", tenant.toString())
                                                .claim(
                                                        "environments",
                                                        List.of(environment.toString())))
                        .authorities(
                                new org.springframework.security.core.authority
                                        .SimpleGrantedAuthority("ROLE_READER"),
                                new org.springframework.security.core.authority
                                        .SimpleGrantedAuthority("PERM_API_READ"));
        mvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                        "/api/v1/entities")
                                .with(auth))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isOk());
        mvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                        "/api/v1/entities/" + entity() + "/state")
                                .param("at", t.toString())
                                .with(auth))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isOk());
        mvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        "/api/v1/collections")
                                .with(auth)
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isForbidden());
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(
            named = "PERFORMANCE_TEST",
            matches = "true")
    void benchmarkFortyThousandEntities() throws Exception {
        int count = 40_000, batchSize = 200;
        long[] times = new long[3];
        for (int cycle = 0; cycle < 3; cycle++) {
            var execution = scope(t.plusSeconds(cycle * 720L));
            long start = System.nanoTime();
            for (int offset = 0; offset < count; offset += batchSize) {
                var batch = new ArrayList<ProviderObservation>();
                for (int i = offset; i < offset + batchSize; i++) {
                    byte[] data = new byte[3700];
                    new Random(i).nextBytes(data);
                    var payload =
                            Json.MAPPER
                                    .createObjectNode()
                                    .put("displayName", "host-" + i)
                                    .put(
                                            "monitoring",
                                            cycle == 2 && i < 800 ? "INFRASTRUCTURE" : "FULL_STACK")
                                    .put("attributes", Base64.getEncoder().encodeToString(data));
                    batch.add(new ProviderObservation("HOST-" + i, payload, "v1", null, List.of()));
                }
                writer.apply(execution, batch);
            }
            times[cycle] = (System.nanoTime() - start) / 1_000_000;
        }
        assertThat(versions()).isEqualTo(40_800);
        String plan =
                db.sql(
                                "EXPLAIN (ANALYZE,BUFFERS,WAL,FORMAT JSON) SELECT e.id,v.version"
                                    + " FROM pop_driftlens_svc.entity e JOIN"
                                    + " pop_driftlens_svc.entity_version v ON v.entity_id=e.id AND"
                                    + " v.valid_to IS NULL WHERE e.tenant_id=? AND"
                                    + " e.environment_id=? AND e.domain='HOST' ORDER BY e.id LIMIT"
                                    + " 100")
                        .params(tenant, environment)
                        .query(String.class)
                        .single();
        var report =
                Map.of(
                        "database",
                        db.sql("SELECT version()").query(String.class).single(),
                        "java",
                        System.getProperty("java.version"),
                        "os",
                        System.getProperty("os.name"),
                        "entities",
                        count,
                        "approxPayloadBytes",
                        5000,
                        "batchSize",
                        batchSize,
                        "firstCollectionMs",
                        times[0],
                        "unchangedCollectionMs",
                        times[1],
                        "twoPercentChangesMs",
                        times[2],
                        "persistedVersions",
                        versions());
        java.nio.file.Path output = java.nio.file.Path.of("../../docs/performance-results.json");
        java.nio.file.Files.writeString(output, Json.write(report) + "\n");
        java.nio.file.Files.writeString(
                java.nio.file.Path.of("../../docs/performance-query-plan.json"), plan + "\n");
    }

    @Test
    void relationshipRulesAreVersionedAndHistoricalResultsArePreserved() {
        UUID rule =
                assessments.saveRule(
                        access(),
                        null,
                        "tag-removal",
                        Json.read(
                                "{\"path\":\"/relationships/TAG\",\"operator\":\"REMOVED\",\"classification\":\"REGRESSION\",\"criticality\":\"HIGH\"}"));
        var linked =
                new ProviderObservation(
                        "HOST-1",
                        Json.read("{\"x\":1}"),
                        "v1",
                        null,
                        List.of(
                                new ProviderLink(
                                        "tag-1",
                                        "TAG",
                                        "TAGGED_WITH",
                                        "entities",
                                        Json.read("{\"key\":\"required\"}"))));
        writer.apply(scope(t), List.of(linked));
        writer.apply(scope(t.plusSeconds(1)), List.of(host("{\"x\":1}")));
        UUID change =
                db.sql(
                                "SELECT id FROM pop_driftlens_svc.entity_change WHERE tenant_id=?"
                                    + " AND subject_type='RELATIONSHIP' ORDER BY detected_at DESC"
                                    + " LIMIT 1")
                        .param(tenant)
                        .query(UUID.class)
                        .single();
        UUID run = UUID.randomUUID();
        evaluations.evaluateChange(tenant, change, run);
        evaluations.evaluateChange(tenant, change, run);
        assertThat(
                        db.sql(
                                        "SELECT classification FROM"
                                            + " pop_driftlens_svc.assessment_result WHERE"
                                            + " tenant_id=?")
                                .param(tenant)
                                .query(String.class)
                                .list())
                .containsExactly("REGRESSION");
        assessments.saveRule(
                access(),
                rule,
                "tag-removal",
                Json.read(
                        "{\"path\":\"/relationships/TAG\",\"operator\":\"REMOVED\",\"classification\":\"NEUTRAL\",\"criticality\":\"LOW\"}"));
        evaluations.evaluateChange(tenant, change, UUID.randomUUID());
        assertThat(
                        db.sql(
                                        "SELECT classification FROM"
                                            + " pop_driftlens_svc.assessment_result WHERE"
                                            + " tenant_id=? ORDER BY assessed_at")
                                .param(tenant)
                                .query(String.class)
                                .list())
                .containsExactly("REGRESSION", "NEUTRAL");
        assertThat(versions()).isEqualTo(1);
    }

    @Test
    void changedNormalizerPolicyCreatesTechnicalVersionWithoutFalseRegression() {
        writer.apply(scope(t), List.of(host("{\"x\":1,\"volatile\":1}")));
        policies.create(
                access(),
                DomainType.HOST,
                new NormalizationPolicy("2", Set.of(), Set.of("/volatile")));
        writer.apply(scope(t.plusSeconds(1)), List.of(host("{\"x\":1,\"volatile\":2}")));
        UUID change =
                db.sql(
                                "SELECT id FROM pop_driftlens_svc.entity_change WHERE tenant_id=?"
                                    + " ORDER BY detected_at DESC LIMIT 1")
                        .param(tenant)
                        .query(UUID.class)
                        .single();
        evaluations.evaluateChange(tenant, change, UUID.randomUUID());
        assertThat(versions()).isEqualTo(2);
        assertThat(
                        db.sql(
                                        "SELECT classification FROM"
                                            + " pop_driftlens_svc.assessment_result WHERE"
                                            + " tenant_id=?")
                                .param(tenant)
                                .query(String.class)
                                .single())
                .isEqualTo("UNKNOWN");
    }

    @Test
    void environmentScopedRuleVersionsAreNotVisibleOutsideAuthorizedEnvironment() {
        var definition =
                Json.read(
                        "{\"path\":\"/value/enabled\",\"operator\":\"EQUALS\",\"after\":false,\"classification\":\"REGRESSION\",\"criticality\":\"HIGH\",\"environmentId\":\""
                                + environment
                                + "\"}");
        UUID rule = assessments.saveRule(access(), null, "environment-only", definition);
        assertThat(assessmentQueries.ruleVersions(access(), rule, null, 100).items()).hasSize(1);
        assertThat(
                        assessmentQueries
                                .ruleVersions(
                                        new AccessScope(tenant, List.of(), "no-environments"),
                                        rule,
                                        null,
                                        100)
                                .items())
                .isEmpty();
    }

    @Test
    void retentionDropsOnlyExpiredStagingAndExpiredReplayDoesNotReconcile() {
        org.mockito.Mockito.doAnswer(
                        invocation -> {
                            java.util.function.Consumer<ProviderPage> sink =
                                    invocation.getArgument(1);
                            sink.accept(
                                    new ProviderPage(
                                            "/api/v2/entities",
                                            Json.read("{\"entities\":[]}"),
                                            List.of(host("{\"x\":1}"))));
                            return null;
                        })
                .when(hostCollector)
                .collect(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.when(hostCollector.provider()).thenReturn("DYNATRACE");
        org.mockito.Mockito.when(hostCollector.domain()).thenReturn(DomainType.HOST);
        UUID execution = collections.enqueue(access(), collection, "FULL_SYNC", null);
        worker.next();
        assertThat(collections.execution(access(), execution).get("status")).isEqualTo("COMPLETED");
        db.sql(
                        "UPDATE pop_driftlens_svc.collection_execution SET"
                            + " finished_at=now()-interval '10 days' WHERE id=?")
                .param(execution)
                .update();
        scheduler.expireStaging(7);
        assertThat(
                        db.sql(
                                        "SELECT count(*) FROM pop_driftlens_svc.collection_staging"
                                            + " WHERE execution_id=?")
                                .param(execution)
                                .query(Long.class)
                                .single())
                .isZero();
        UUID replay = collections.retry(access(), execution);
        worker.next();
        assertThat(collections.execution(access(), replay).get("error_code"))
                .isEqualTo("REPLAY_SOURCE_EXPIRED");
        assertThat(versions()).isEqualTo(1);
        assertThat(queries.entity(access(), entity()).get("state")).isEqualTo("ACTIVE");
    }

    @Test
    void quartzJobsUseConstructorInjection() throws Exception {
        var scheduler = org.mockito.Mockito.mock(org.quartz.Scheduler.class);
        for (var type :
                List.of(
                        CollectionMaintenanceJob.class,
                        CollectionExecutionJob.class,
                        AssessmentOutboxJob.class)) {
            var bundle = org.mockito.Mockito.mock(org.quartz.spi.TriggerFiredBundle.class);
            org.mockito.Mockito.when(bundle.getJobDetail())
                    .thenReturn(
                            org.quartz.JobBuilder.newJob(type)
                                    .withIdentity(type.getSimpleName())
                                    .build());
            assertThat(quartzJobFactory.newJob(bundle, scheduler)).isInstanceOf(type);
        }
    }
}
