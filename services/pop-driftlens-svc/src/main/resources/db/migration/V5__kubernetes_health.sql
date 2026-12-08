-- Additive feature storage. Existing applied migrations remain unchanged.
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
ALTER TABLE pop_driftlens_svc.collection_definition DROP CONSTRAINT collection_definition_domain_check;
ALTER TABLE pop_driftlens_svc.collection_definition ADD CONSTRAINT collection_definition_domain_check
 CHECK (domain IN ('HOST','SERVICE','MONITORING_CONFIGURATION','MANAGEMENT_ZONE','TAG','OWNERSHIP','SLO_CONFIGURATION','ACTIVE_GATE_CONFIGURATION','ALERTING_POLICY','KUBERNETES'));
ALTER TABLE pop_driftlens_svc.collection_definition ADD CONSTRAINT kubernetes_on_demand CHECK (domain <> 'KUBERNETES' OR NOT enabled);
CREATE TABLE pop_driftlens_svc.kubernetes_connection (
 tenant_id uuid NOT NULL, environment_id uuid NOT NULL, platform_url text NOT NULL,
 secret_ref text NOT NULL, catalog jsonb NOT NULL DEFAULT '{}', checked_at timestamptz,
 PRIMARY KEY (tenant_id, environment_id),
 FOREIGN KEY (tenant_id, environment_id) REFERENCES pop_driftlens_svc.provider_environment(tenant_id,id)
);
-- Bounded immutable snapshots: JSON arrays are deliberately capped by the collector.
-- Each snapshot is selected by tenant + execution before expanding an array for pagination.
CREATE TABLE pop_driftlens_svc.kubernetes_snapshot (
 tenant_id uuid NOT NULL, execution_id uuid NOT NULL, environment_id uuid NOT NULL,
 cluster_uid text NOT NULL, scope jsonb NOT NULL, snapshot jsonb NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY (tenant_id, execution_id),
 FOREIGN KEY (tenant_id, execution_id) REFERENCES pop_driftlens_svc.collection_execution(tenant_id,id),
 FOREIGN KEY (tenant_id, environment_id) REFERENCES pop_driftlens_svc.provider_environment(tenant_id,id),
 CONSTRAINT kubernetes_snapshot_size CHECK (octet_length(snapshot::text) <= 12000000)
);
CREATE INDEX ix_kubernetes_snapshot_environment ON pop_driftlens_svc.kubernetes_snapshot(tenant_id,environment_id,created_at,execution_id);
