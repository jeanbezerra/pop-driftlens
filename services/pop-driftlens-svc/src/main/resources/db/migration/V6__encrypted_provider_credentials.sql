-- Tokens are authenticated ciphertext. The encryption key is never stored in PostgreSQL.
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
CREATE TABLE pop_driftlens_svc.provider_credential (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL REFERENCES pop_driftlens_svc.tenant(id),
 provider_id text NOT NULL REFERENCES pop_driftlens_svc.provider(id),
 kind text NOT NULL CHECK(kind IN ('API_TOKEN','PLATFORM_TOKEN','API_KEY','APPLICATION_KEY','USER_API_KEY')),
 name text NOT NULL CHECK(length(name) BETWEEN 1 AND 100), enabled boolean NOT NULL DEFAULT true,
 expires_at timestamptz, key_id text NOT NULL, nonce bytea NOT NULL CHECK(octet_length(nonce)=12),
 ciphertext bytea NOT NULL CHECK(octet_length(ciphertext) BETWEEN 17 AND 16400),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id), UNIQUE(tenant_id,provider_id,kind,name)
);
CREATE INDEX ix_provider_credential_catalog ON pop_driftlens_svc.provider_credential(tenant_id,provider_id,kind,id);
