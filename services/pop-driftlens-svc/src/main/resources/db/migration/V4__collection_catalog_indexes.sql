-- Supports bounded lookups of the latest run for each collection in a catalog page.
CREATE INDEX ix_execution_collection_latest
    ON pop_driftlens_svc.collection_execution (tenant_id, collection_id, requested_at DESC, id DESC);
CREATE INDEX ix_collection_catalog
    ON pop_driftlens_svc.collection_definition (tenant_id, environment_id, domain, id);
