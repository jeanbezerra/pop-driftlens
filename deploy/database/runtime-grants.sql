-- Run as the schema owner after Flyway; replace the existing runtime role name as appropriate.
-- The role must already exist and must not own the tables or possess SUPERUSER/BYPASSRLS.
GRANT USAGE ON SCHEMA pop_driftlens_svc TO driftlens_runtime;
GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA pop_driftlens_svc TO driftlens_runtime;
REVOKE INSERT, UPDATE ON pop_driftlens_svc.flyway_schema_history,pop_driftlens_svc.provider,pop_driftlens_svc.indicator_definition FROM driftlens_runtime;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA pop_driftlens_svc TO driftlens_runtime;
REVOKE UPDATE ON pop_driftlens_svc.entity_version,pop_driftlens_svc.entity_relationship_version,pop_driftlens_svc.entity_change,pop_driftlens_svc.entity_change_attribute,
 pop_driftlens_svc.assessment_rule_version,pop_driftlens_svc.assessment_result,pop_driftlens_svc.normalization_policy,pop_driftlens_svc.indicator_snapshot,pop_driftlens_svc.administrative_audit FROM driftlens_runtime;
GRANT UPDATE(valid_to) ON pop_driftlens_svc.entity_version,pop_driftlens_svc.entity_relationship_version TO driftlens_runtime;
GRANT DELETE ON pop_driftlens_svc.collection_staging TO driftlens_runtime;
-- Quartz owns a durable scheduling queue and legitimately deletes its own triggers/jobs.
-- Identifiers originate in the trusted system catalog and are quoted with %I.
DO $$
DECLARE quartz_table record;
BEGIN
 FOR quartz_table IN SELECT tablename FROM pg_catalog.pg_tables WHERE schemaname='pop_driftlens_svc' AND tablename LIKE 'qrtz\_%' ESCAPE '\'
 LOOP EXECUTE format('GRANT DELETE ON TABLE pop_driftlens_svc.%I TO driftlens_runtime',quartz_table.tablename); END LOOP;
END $$;
REVOKE CREATE ON SCHEMA pop_driftlens_svc FROM PUBLIC;
-- RBAC definitions are migration-managed; runtime only manages user assignments.
REVOKE INSERT, UPDATE ON pop_driftlens_svc.auth_role,pop_driftlens_svc.auth_permission,
 pop_driftlens_svc.auth_role_permission FROM driftlens_runtime;
GRANT DELETE ON pop_driftlens_svc.auth_user_role,pop_driftlens_svc.auth_user_environment TO driftlens_runtime;

-- Kubernetes snapshots are immutable; only opt-in retention deletes them.
REVOKE UPDATE ON pop_driftlens_svc.kubernetes_snapshot FROM driftlens_runtime;
GRANT DELETE ON pop_driftlens_svc.kubernetes_snapshot TO driftlens_runtime;
