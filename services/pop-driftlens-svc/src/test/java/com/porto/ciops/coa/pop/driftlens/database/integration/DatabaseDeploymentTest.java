package com.porto.ciops.coa.pop.driftlens.database.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.porto.ciops.coa.pop.driftlens.assessment.job.AssessmentOutboxJob;
import com.porto.ciops.coa.pop.driftlens.collection.job.CollectionExecutionJob;
import com.porto.ciops.coa.pop.driftlens.collection.job.CollectionMaintenanceJob;
import com.porto.ciops.coa.pop.driftlens.support.configuration.TestAuthenticationConfiguration;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;

import org.junit.jupiter.api.Test;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
        properties = {
            "spring.quartz.auto-startup=false",
            "logging.level.root=WARN",
            "logging.level.org.springframework=WARN"
        })
@Import(TestAuthenticationConfiguration.class)
class DatabaseDeploymentTest {
    @Autowired JdbcClient jdbc;
    @Autowired Scheduler scheduler;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.configure(registry);
    }

    @Test
    void serviceDataAndFlywayHistoryBelongToTheRequestedSchema() {
        assertThat(jdbc.sql("SELECT current_setting('server_version_num')::integer")
                .query(Integer.class).single()).isBetween(180000, 189999);
        assertThat(jdbc.sql("SELECT current_schema()").query(String.class).single())
                .isEqualTo("pop_driftlens_svc");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM information_schema.tables WHERE"
                                            + " table_schema='pop_driftlens_svc' AND"
                                            + " table_type='BASE TABLE'")
                                .query(Long.class)
                                .single())
                .isEqualTo(43);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM information_schema.tables WHERE"
                                            + " table_schema='public' AND table_name IN"
                                            + " ('entity','entity_version','qrtz_job_details','flyway_schema_history')")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void initialMigrationAndAdditiveIdentityMigrationCreateTheFinalModel() {
        assertThat(
                        jdbc.sql(
                                        "SELECT script FROM pop_driftlens_svc.flyway_schema_history"
                                            + " WHERE type='SQL' AND success ORDER BY"
                                            + " installed_rank")
                                .query(String.class)
                                .list())
                .containsExactly("V1__deploy_pop_driftlens_svc.sql", "V2__local_identity_and_rbac.sql",
                        "V3__default_observability_providers.sql", "V4__collection_catalog_indexes.sql", "V5__kubernetes_health.sql", "V6__encrypted_provider_credentials.sql", "V7__kubernetes_scheduled_collections.sql");
        assertThat(jdbc.sql("SELECT id FROM pop_driftlens_svc.provider ORDER BY id")
                .query(String.class).list()).contains("DYNATRACE", "DATADOG", "NEW_RELIC");
        assertThat(
                        jdbc.sql("SELECT count(*) FROM pop_driftlens_svc.indicator_definition")
                                .query(Long.class)
                                .single())
                .isEqualTo(13);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM pg_constraint WHERE"
                                            + " connamespace='pop_driftlens_svc'::regnamespace AND"
                                            + " conname IN"
                                            + " ('entity_version_no_overlap','relationship_no_overlap','uq_assessment_run','uq_rule_name')")
                                .query(Long.class)
                                .single())
                .isEqualTo(4);
    }

    @Test
    void quartzUsesTheSchemaQualifiedPersistentTables() throws Exception {
        assertThat(scheduler.getJobDetail(JobKey.jobKey("collection-scheduler")).getJobClass())
                .isEqualTo(CollectionMaintenanceJob.class);
        assertThat(scheduler.getJobDetail(JobKey.jobKey("collection-worker-1")).getJobClass())
                .isEqualTo(CollectionExecutionJob.class);
        assertThat(scheduler.getJobDetail(JobKey.jobKey("collection-worker-2")).getJobClass())
                .isEqualTo(CollectionExecutionJob.class);
        assertThat(scheduler.getJobDetail(JobKey.jobKey("assessment-outbox")).getJobClass())
                .isEqualTo(AssessmentOutboxJob.class);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM pg_catalog.pg_tables WHERE"
                                            + " schemaname='pop_driftlens_svc' AND tablename LIKE"
                                            + " 'qrtz_%'")
                                .query(Long.class)
                                .single())
                .isEqualTo(11);
    }
}
