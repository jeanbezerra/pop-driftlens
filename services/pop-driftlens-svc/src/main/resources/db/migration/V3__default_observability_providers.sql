-- Canonical catalog entries. Collection availability is derived from installed connectors.
INSERT INTO pop_driftlens_svc.provider (id, name)
VALUES ('DYNATRACE', 'Dynatrace'),
       ('DATADOG', 'Datadog'),
       ('NEW_RELIC', 'New Relic')
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name;
