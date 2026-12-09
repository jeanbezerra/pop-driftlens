-- Existing definitions and immutable snapshots are preserved. Enable only after configuring a collector.
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
ALTER TABLE pop_driftlens_svc.collection_definition DROP CONSTRAINT kubernetes_on_demand;
