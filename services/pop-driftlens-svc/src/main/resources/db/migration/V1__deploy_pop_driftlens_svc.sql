-- Final initial deployment for database pop_db, service schema pop_driftlens_svc.
-- Flyway controls the transaction and schema history. For standalone validation use psql -1.
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
CREATE SCHEMA IF NOT EXISTS pop_driftlens_svc;
SET LOCAL search_path = pg_catalog, pop_driftlens_svc;
CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA pop_driftlens_svc;
CREATE TABLE pop_driftlens_svc.tenant (id uuid PRIMARY KEY, name text NOT NULL);
CREATE TABLE pop_driftlens_svc.provider (id text PRIMARY KEY, name text NOT NULL);
INSERT INTO pop_driftlens_svc.provider (id,name) VALUES ('DYNATRACE','Dynatrace');
CREATE TABLE pop_driftlens_svc.provider_environment (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES pop_driftlens_svc.tenant(id),
 provider_id text NOT NULL REFERENCES pop_driftlens_svc.provider(id), name text NOT NULL,
 base_url text NOT NULL, secret_ref text NOT NULL, enabled boolean NOT NULL DEFAULT true,
 UNIQUE (tenant_id,id), UNIQUE (tenant_id,provider_id,name)
);
CREATE TABLE pop_driftlens_svc.collection_definition (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, environment_id uuid NOT NULL,
 domain text NOT NULL CHECK (domain IN ('HOST','SERVICE','MONITORING_CONFIGURATION','MANAGEMENT_ZONE','TAG','OWNERSHIP','SLO_CONFIGURATION','ACTIVE_GATE_CONFIGURATION','ALERTING_POLICY')),
 config jsonb NOT NULL DEFAULT '{}', interval_seconds integer NOT NULL DEFAULT 720 CHECK (interval_seconds >= 60),
 enabled boolean NOT NULL DEFAULT true, next_run_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY (tenant_id,environment_id) REFERENCES pop_driftlens_svc.provider_environment(tenant_id,id),
 UNIQUE (tenant_id,id), UNIQUE (tenant_id,environment_id,domain)
);
CREATE TABLE pop_driftlens_svc.collection_execution (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, collection_id uuid NOT NULL,
 mode text NOT NULL CHECK (mode IN ('FULL_SYNC','RECONCILIATION','REPROCESSING')),
 status text NOT NULL CHECK (status IN ('PENDING','QUEUED','RUNNING','COMPLETED','PARTIALLY_COMPLETED','FAILED','CANCELLED')),
 requested_at timestamptz NOT NULL DEFAULT now(), observed_at timestamptz,
 started_at timestamptz, finished_at timestamptz, heartbeat_at timestamptz,
 cancel_requested boolean NOT NULL DEFAULT false, complete boolean NOT NULL DEFAULT false,
 pages integer NOT NULL DEFAULT 0, processed integer NOT NULL DEFAULT 0,
 staged_count integer NOT NULL DEFAULT 0, replay_protected_until timestamptz,
 error_code text, parent_execution_id uuid REFERENCES pop_driftlens_svc.collection_execution(id), config_snapshot jsonb NOT NULL,
 FOREIGN KEY (tenant_id,collection_id) REFERENCES pop_driftlens_svc.collection_definition(tenant_id,id), UNIQUE (tenant_id,id)
);
CREATE UNIQUE INDEX uq_collection_inflight ON pop_driftlens_svc.collection_execution(collection_id) WHERE status IN ('PENDING','QUEUED','RUNNING');
CREATE INDEX ix_execution_queue ON pop_driftlens_svc.collection_execution(requested_at,id) WHERE status='QUEUED';
CREATE INDEX ix_execution_tenant ON pop_driftlens_svc.collection_execution(tenant_id,requested_at,id);
CREATE TABLE pop_driftlens_svc.collection_checkpoint (
 execution_id uuid NOT NULL REFERENCES pop_driftlens_svc.collection_execution(id), page integer NOT NULL,
 operation text NOT NULL, raw_key text NOT NULL, checksum text NOT NULL, collected_at timestamptz NOT NULL,
 status text NOT NULL DEFAULT 'STAGED', PRIMARY KEY(execution_id,page)
);
CREATE TABLE pop_driftlens_svc.collection_staging (
 execution_id uuid NOT NULL REFERENCES pop_driftlens_svc.collection_execution(id), external_id text NOT NULL,
 payload jsonb NOT NULL, relationships jsonb NOT NULL DEFAULT '[]', schema_version text NOT NULL,
 source_modified_at timestamptz, processed boolean NOT NULL DEFAULT false,
 PRIMARY KEY(execution_id,external_id)
);
CREATE INDEX ix_staging_pending ON pop_driftlens_svc.collection_staging(execution_id,external_id) WHERE NOT processed;
CREATE TABLE pop_driftlens_svc.entity (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, provider_id text NOT NULL REFERENCES pop_driftlens_svc.provider(id),
 environment_id uuid NOT NULL, domain text NOT NULL, external_id text NOT NULL,
 FOREIGN KEY (tenant_id,environment_id) REFERENCES pop_driftlens_svc.provider_environment(tenant_id,id),
 UNIQUE (tenant_id,provider_id,environment_id,domain,external_id), UNIQUE(tenant_id,id)
);
CREATE INDEX ix_entity_inventory ON pop_driftlens_svc.entity(tenant_id,environment_id,domain,id);
CREATE TABLE pop_driftlens_svc.entity_version (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, entity_id uuid NOT NULL,
 version integer NOT NULL CHECK(version > 0), payload jsonb NOT NULL,
 content_hash text NOT NULL CHECK(length(content_hash)=64), valid_from timestamptz NOT NULL, valid_to timestamptz,
 collected_at timestamptz NOT NULL, source_modified_at timestamptz, execution_id uuid NOT NULL REFERENCES pop_driftlens_svc.collection_execution(id),
 normalizer_version text NOT NULL, schema_version text NOT NULL, deleted boolean NOT NULL DEFAULT false,
 previous_version_id uuid REFERENCES pop_driftlens_svc.entity_version(id),
 FOREIGN KEY(tenant_id,entity_id) REFERENCES pop_driftlens_svc.entity(tenant_id,id),
 UNIQUE(entity_id,version), UNIQUE(tenant_id,id), CHECK(valid_to IS NULL OR valid_to > valid_from),
 CONSTRAINT entity_version_no_overlap EXCLUDE USING gist (entity_id WITH =, tstzrange(valid_from,valid_to,'[)') WITH &&)
);
CREATE UNIQUE INDEX uq_entity_current_version ON pop_driftlens_svc.entity_version(entity_id) WHERE valid_to IS NULL;
CREATE INDEX ix_version_time ON pop_driftlens_svc.entity_version(entity_id,valid_from DESC);
CREATE TABLE pop_driftlens_svc.entity_observation (
 entity_id uuid PRIMARY KEY REFERENCES pop_driftlens_svc.entity(id), last_seen_at timestamptz NOT NULL,
 last_execution_id uuid NOT NULL REFERENCES pop_driftlens_svc.collection_execution(id), collection_id uuid NOT NULL REFERENCES pop_driftlens_svc.collection_definition(id),
 state text NOT NULL DEFAULT 'ACTIVE' CHECK(state IN ('ACTIVE','MISSING','OUT_OF_SCOPE','DELETED','UNKNOWN')),
 missing_count integer NOT NULL DEFAULT 0, missing_since timestamptz, last_reconciled_at timestamptz
);
CREATE INDEX ix_observation_collection ON pop_driftlens_svc.entity_observation(collection_id,entity_id);
CREATE TABLE pop_driftlens_svc.entity_change (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, entity_id uuid NOT NULL,
 previous_version_id uuid REFERENCES pop_driftlens_svc.entity_version(id), current_version_id uuid NOT NULL REFERENCES pop_driftlens_svc.entity_version(id),
 operation text NOT NULL CHECK(operation IN ('CREATED','UPDATED','MISSING','DELETED','REACTIVATED')),
 detected_at timestamptz NOT NULL, patch jsonb NOT NULL, technical boolean NOT NULL DEFAULT false,
 subject_type text NOT NULL DEFAULT 'ENTITY' CHECK(subject_type IN ('ENTITY','RELATIONSHIP')),
 before_context jsonb, after_context jsonb,
 FOREIGN KEY(tenant_id,entity_id) REFERENCES pop_driftlens_svc.entity(tenant_id,id), UNIQUE(tenant_id,id)
);
CREATE INDEX ix_change_history ON pop_driftlens_svc.entity_change(tenant_id,detected_at,id);
CREATE INDEX ix_change_entity ON pop_driftlens_svc.entity_change(entity_id,detected_at,id);
CREATE TABLE pop_driftlens_svc.entity_change_attribute (
 change_id uuid NOT NULL REFERENCES pop_driftlens_svc.entity_change(id), ordinal integer NOT NULL,
 path text NOT NULL, operation text NOT NULL, previous_value jsonb, current_value jsonb,
 category text NOT NULL DEFAULT 'STRUCTURAL', PRIMARY KEY(change_id,ordinal)
);
CREATE TABLE pop_driftlens_svc.entity_relationship (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, source_entity_id uuid NOT NULL,
 target_external_id text NOT NULL, target_domain text NOT NULL, type text NOT NULL, origin text NOT NULL,
 FOREIGN KEY(tenant_id,source_entity_id) REFERENCES pop_driftlens_svc.entity(tenant_id,id),
 UNIQUE(source_entity_id,target_external_id,target_domain,type,origin)
);
CREATE TABLE pop_driftlens_svc.entity_relationship_version (
 id uuid PRIMARY KEY, relationship_id uuid NOT NULL REFERENCES pop_driftlens_svc.entity_relationship(id),
 valid_from timestamptz NOT NULL, valid_to timestamptz, observed_at timestamptz NOT NULL,
 metadata jsonb NOT NULL, CHECK(valid_to IS NULL OR valid_to > valid_from),
 CONSTRAINT relationship_no_overlap EXCLUDE USING gist (relationship_id WITH =, tstzrange(valid_from,valid_to,'[)') WITH &&)
);
CREATE UNIQUE INDEX uq_relationship_current ON pop_driftlens_svc.entity_relationship_version(relationship_id) WHERE valid_to IS NULL;
CREATE TABLE pop_driftlens_svc.normalization_policy (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES pop_driftlens_svc.tenant(id), domain text NOT NULL,
 version text NOT NULL, excluded_paths jsonb NOT NULL DEFAULT '[]', included_paths jsonb NOT NULL DEFAULT '[]',
 timestamp_paths jsonb NOT NULL DEFAULT '[]', unordered_paths jsonb NOT NULL DEFAULT '[]',
 created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,domain,version)
);
CREATE INDEX ix_normalization_latest ON pop_driftlens_svc.normalization_policy(tenant_id,domain,created_at DESC,id DESC);
CREATE TABLE pop_driftlens_svc.assessment_rule (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES pop_driftlens_svc.tenant(id), name text NOT NULL, UNIQUE(tenant_id,id),
 CONSTRAINT uq_rule_name UNIQUE(tenant_id,name)
);
CREATE TABLE pop_driftlens_svc.assessment_rule_version (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, rule_id uuid NOT NULL, version integer NOT NULL,
 definition jsonb NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,rule_id) REFERENCES pop_driftlens_svc.assessment_rule(tenant_id,id), UNIQUE(rule_id,version)
);
CREATE TABLE pop_driftlens_svc.assessment_result (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, change_id uuid NOT NULL,
 rule_version_id uuid REFERENCES pop_driftlens_svc.assessment_rule_version(id), run_id uuid NOT NULL,
 classification text NOT NULL CHECK(classification IN ('IMPROVEMENT','REGRESSION','NEUTRAL','UNKNOWN')),
 criticality text NOT NULL CHECK(criticality IN ('INFORMATIONAL','LOW','MEDIUM','HIGH','CRITICAL')),
 reason text NOT NULL, assessed_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,change_id) REFERENCES pop_driftlens_svc.entity_change(tenant_id,id),
 -- The default evaluator has no rule version; retries must also be unique for NULL.
 CONSTRAINT uq_assessment_run UNIQUE NULLS NOT DISTINCT(change_id,rule_version_id,run_id)
);
CREATE INDEX ix_assessment_tenant ON pop_driftlens_svc.assessment_result(tenant_id,assessed_at,id);
CREATE TABLE pop_driftlens_svc.indicator_definition (
 id text PRIMARY KEY, name text NOT NULL, definition text NOT NULL, formula text NOT NULL,
 unit text NOT NULL, desired_direction text NOT NULL, baseline numeric, threshold numeric
);
INSERT INTO pop_driftlens_svc.indicator_definition(id,name,definition,formula,unit,desired_direction) VALUES
 ('known_entities','Known entities','Known state by domain, not corporate coverage','count(active snapshots)','count','CONTEXTUAL'),
 ('ownership_coverage','Ownership coverage','Known ownership associations','owned / known','ratio','UP'),
 ('tag_coverage','Tag coverage','Entities with at least one known tag','tagged / known','ratio','UP'),
('added_entities','Added entities','Entities created in the collection','count(CREATED)','count','CONTEXTUAL'),
 ('removed_entities','Removed entities','Explicitly confirmed deletions','count(DELETED)','count','CONTEXTUAL'),
 ('oneagent_versions','OneAgent versions','Versions exposed by host properties','group by properties.agentVersion','distribution','CONTEXTUAL'),
 ('host_monitoring_modes','Host monitoring modes','Modes exposed by host properties','group by properties.monitoringMode','distribution','CONTEXTUAL'),
 ('activegate_versions','ActiveGate versions','Structural gateway versions','group by version','distribution','CONTEXTUAL'),
 ('enabled_configurations','Enabled configurations','Objects with an explicit enabled boolean','count(value.enabled=true)','count','CONTEXTUAL'),
 ('disabled_configurations','Disabled configurations','Objects with an explicit disabled boolean','count(value.enabled=false)','count','CONTEXTUAL'),
 ('collection_completeness','Collection completeness','All staged observations promoted','processed / staged','ratio','UP'),
 ('required_tag_coverage','Required tag coverage','All configured required tag keys known on observed entities','conformant / known','ratio','UP'),
 ('orphaned_entities','Entities without ownership','Only when ownership capability was collected','known - owned','count','DOWN');
CREATE TABLE pop_driftlens_svc.indicator_snapshot (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES pop_driftlens_svc.tenant(id), environment_id uuid NOT NULL,
 indicator_id text NOT NULL REFERENCES pop_driftlens_svc.indicator_definition(id), reference_at timestamptz NOT NULL,
 domain text NOT NULL, numerator numeric NOT NULL, denominator numeric, value numeric,
 quality text NOT NULL, dimensions jsonb NOT NULL DEFAULT '{}'
);
CREATE INDEX ix_indicator_history ON pop_driftlens_svc.indicator_snapshot(tenant_id,indicator_id,reference_at,id);
CREATE UNIQUE INDEX uq_indicator_observation ON pop_driftlens_svc.indicator_snapshot(tenant_id,environment_id,indicator_id,domain,reference_at);
CREATE TABLE pop_driftlens_svc.outbox_event (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES pop_driftlens_svc.tenant(id), type text NOT NULL,
 aggregate_id uuid NOT NULL, payload jsonb NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 processed_at timestamptz, attempts integer NOT NULL DEFAULT 0, available_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ix_outbox_pending ON pop_driftlens_svc.outbox_event(available_at,id) WHERE processed_at IS NULL;
CREATE TABLE pop_driftlens_svc.administrative_audit (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES pop_driftlens_svc.tenant(id), subject text NOT NULL,
 action text NOT NULL, resource_id text NOT NULL, occurred_at timestamptz NOT NULL DEFAULT now(),
 details jsonb NOT NULL DEFAULT '{}'
);

-- Persistent Quartz scheduler. Identifiers are explicitly service-scoped.
-- Quartz upstream PostgreSQL schema, distributed under Apache 2.0.
-- Thanks to Patrick Lightbody for submitting this...
--
-- In your Quartz properties file, you'll need to set 
-- org.quartz.jobStore.driverDelegateClass = org.quartz.impl.jdbcjobstore.PostgreSQLDelegate


CREATE TABLE pop_driftlens_svc.qrtz_job_details
(
  SCHED_NAME        VARCHAR(120) NOT NULL,
  JOB_NAME          VARCHAR(200) NOT NULL,
  JOB_GROUP         VARCHAR(200) NOT NULL,
  DESCRIPTION       VARCHAR(250) NULL,
  JOB_CLASS_NAME    VARCHAR(250) NOT NULL,
  IS_DURABLE        BOOL         NOT NULL,
  IS_NONCONCURRENT  BOOL         NOT NULL,
  IS_UPDATE_DATA    BOOL         NOT NULL,
  REQUESTS_RECOVERY BOOL         NOT NULL,
  JOB_DATA          BYTEA        NULL,
  PRIMARY KEY (SCHED_NAME, JOB_NAME, JOB_GROUP)
);

CREATE TABLE pop_driftlens_svc.qrtz_triggers
(
  SCHED_NAME     VARCHAR(120) NOT NULL,
  TRIGGER_NAME   VARCHAR(200) NOT NULL,
  TRIGGER_GROUP  VARCHAR(200) NOT NULL,
  JOB_NAME       VARCHAR(200) NOT NULL,
  JOB_GROUP      VARCHAR(200) NOT NULL,
  DESCRIPTION    VARCHAR(250) NULL,
  NEXT_FIRE_TIME BIGINT       NULL,
  PREV_FIRE_TIME BIGINT       NULL,
  PRIORITY       INTEGER      NULL,
  TRIGGER_STATE  VARCHAR(16)  NOT NULL,
  TRIGGER_TYPE   VARCHAR(8)   NOT NULL,
  START_TIME     BIGINT       NOT NULL,
  END_TIME       BIGINT       NULL,
  CALENDAR_NAME  VARCHAR(200) NULL,
  MISFIRE_INSTR  SMALLINT     NULL,
  JOB_DATA       BYTEA        NULL,
  PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
  FOREIGN KEY (SCHED_NAME, JOB_NAME, JOB_GROUP)
  REFERENCES pop_driftlens_svc.qrtz_job_details (SCHED_NAME, JOB_NAME, JOB_GROUP)
);

CREATE TABLE pop_driftlens_svc.qrtz_simple_triggers
(
  SCHED_NAME      VARCHAR(120) NOT NULL,
  TRIGGER_NAME    VARCHAR(200) NOT NULL,
  TRIGGER_GROUP   VARCHAR(200) NOT NULL,
  REPEAT_COUNT    BIGINT       NOT NULL,
  REPEAT_INTERVAL BIGINT       NOT NULL,
  TIMES_TRIGGERED BIGINT       NOT NULL,
  PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
  FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  REFERENCES pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
);

CREATE TABLE pop_driftlens_svc.qrtz_cron_triggers
(
  SCHED_NAME      VARCHAR(120) NOT NULL,
  TRIGGER_NAME    VARCHAR(200) NOT NULL,
  TRIGGER_GROUP   VARCHAR(200) NOT NULL,
  CRON_EXPRESSION VARCHAR(120) NOT NULL,
  TIME_ZONE_ID    VARCHAR(80),
  PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
  FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  REFERENCES pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
);

CREATE TABLE pop_driftlens_svc.qrtz_simprop_triggers
(
  SCHED_NAME    VARCHAR(120)   NOT NULL,
  TRIGGER_NAME  VARCHAR(200)   NOT NULL,
  TRIGGER_GROUP VARCHAR(200)   NOT NULL,
  STR_PROP_1    VARCHAR(512)   NULL,
  STR_PROP_2    VARCHAR(512)   NULL,
  STR_PROP_3    VARCHAR(512)   NULL,
  INT_PROP_1    INT            NULL,
  INT_PROP_2    INT            NULL,
  LONG_PROP_1   BIGINT         NULL,
  LONG_PROP_2   BIGINT         NULL,
  DEC_PROP_1    NUMERIC(13, 4) NULL,
  DEC_PROP_2    NUMERIC(13, 4) NULL,
  BOOL_PROP_1   BOOL           NULL,
  BOOL_PROP_2   BOOL           NULL,
  PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
  FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  REFERENCES pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
);

CREATE TABLE pop_driftlens_svc.qrtz_blob_triggers
(
  SCHED_NAME    VARCHAR(120) NOT NULL,
  TRIGGER_NAME  VARCHAR(200) NOT NULL,
  TRIGGER_GROUP VARCHAR(200) NOT NULL,
  BLOB_DATA     BYTEA        NULL,
  PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
  FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
  REFERENCES pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
);

CREATE TABLE pop_driftlens_svc.qrtz_calendars
(
  SCHED_NAME    VARCHAR(120) NOT NULL,
  CALENDAR_NAME VARCHAR(200) NOT NULL,
  CALENDAR      BYTEA        NOT NULL,
  PRIMARY KEY (SCHED_NAME, CALENDAR_NAME)
);


CREATE TABLE pop_driftlens_svc.qrtz_paused_trigger_grps
(
  SCHED_NAME    VARCHAR(120) NOT NULL,
  TRIGGER_GROUP VARCHAR(200) NOT NULL,
  PRIMARY KEY (SCHED_NAME, TRIGGER_GROUP)
);

CREATE TABLE pop_driftlens_svc.qrtz_fired_triggers
(
  SCHED_NAME        VARCHAR(120) NOT NULL,
  ENTRY_ID          VARCHAR(95)  NOT NULL,
  TRIGGER_NAME      VARCHAR(200) NOT NULL,
  TRIGGER_GROUP     VARCHAR(200) NOT NULL,
  INSTANCE_NAME     VARCHAR(200) NOT NULL,
  FIRED_TIME        BIGINT       NOT NULL,
  SCHED_TIME        BIGINT       NOT NULL,
  PRIORITY          INTEGER      NOT NULL,
  STATE             VARCHAR(16)  NOT NULL,
  JOB_NAME          VARCHAR(200) NULL,
  JOB_GROUP         VARCHAR(200) NULL,
  IS_NONCONCURRENT  BOOL         NULL,
  REQUESTS_RECOVERY BOOL         NULL,
  PRIMARY KEY (SCHED_NAME, ENTRY_ID)
);

CREATE TABLE pop_driftlens_svc.qrtz_scheduler_state
(
  SCHED_NAME        VARCHAR(120) NOT NULL,
  INSTANCE_NAME     VARCHAR(200) NOT NULL,
  LAST_CHECKIN_TIME BIGINT       NOT NULL,
  CHECKIN_INTERVAL  BIGINT       NOT NULL,
  PRIMARY KEY (SCHED_NAME, INSTANCE_NAME)
);

CREATE TABLE pop_driftlens_svc.qrtz_locks
(
  SCHED_NAME VARCHAR(120) NOT NULL,
  LOCK_NAME  VARCHAR(40)  NOT NULL,
  PRIMARY KEY (SCHED_NAME, LOCK_NAME)
);

CREATE INDEX idx_qrtz_j_req_recovery
  ON pop_driftlens_svc.qrtz_job_details (SCHED_NAME, REQUESTS_RECOVERY);
CREATE INDEX idx_qrtz_j_grp
  ON pop_driftlens_svc.qrtz_job_details (SCHED_NAME, JOB_GROUP);

CREATE INDEX idx_qrtz_t_j
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, JOB_NAME, JOB_GROUP);
CREATE INDEX idx_qrtz_t_jg
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, JOB_GROUP);
CREATE INDEX idx_qrtz_t_c
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, CALENDAR_NAME);
CREATE INDEX idx_qrtz_t_g
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_GROUP);
CREATE INDEX idx_qrtz_t_state
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_STATE);
CREATE INDEX idx_qrtz_t_n_state
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP, TRIGGER_STATE);
CREATE INDEX idx_qrtz_t_n_g_state
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_GROUP, TRIGGER_STATE);
CREATE INDEX idx_qrtz_t_next_fire_time
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, NEXT_FIRE_TIME);
CREATE INDEX idx_qrtz_t_nft_st
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, TRIGGER_STATE, NEXT_FIRE_TIME);
CREATE INDEX idx_qrtz_t_nft_misfire
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, MISFIRE_INSTR, NEXT_FIRE_TIME);
CREATE INDEX idx_qrtz_t_nft_st_misfire
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, MISFIRE_INSTR, NEXT_FIRE_TIME, TRIGGER_STATE);
CREATE INDEX idx_qrtz_t_nft_st_misfire_grp
  ON pop_driftlens_svc.qrtz_triggers (SCHED_NAME, MISFIRE_INSTR, NEXT_FIRE_TIME, TRIGGER_GROUP, TRIGGER_STATE);

CREATE INDEX idx_qrtz_ft_trig_inst_name
  ON pop_driftlens_svc.qrtz_fired_triggers (SCHED_NAME, INSTANCE_NAME);
CREATE INDEX idx_qrtz_ft_inst_job_req_rcvry
  ON pop_driftlens_svc.qrtz_fired_triggers (SCHED_NAME, INSTANCE_NAME, REQUESTS_RECOVERY);
CREATE INDEX idx_qrtz_ft_j_g
  ON pop_driftlens_svc.qrtz_fired_triggers (SCHED_NAME, JOB_NAME, JOB_GROUP);
CREATE INDEX idx_qrtz_ft_jg
  ON pop_driftlens_svc.qrtz_fired_triggers (SCHED_NAME, JOB_GROUP);
CREATE INDEX idx_qrtz_ft_t_g
  ON pop_driftlens_svc.qrtz_fired_triggers (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP);
CREATE INDEX idx_qrtz_ft_tg
  ON pop_driftlens_svc.qrtz_fired_triggers (SCHED_NAME, TRIGGER_GROUP);
