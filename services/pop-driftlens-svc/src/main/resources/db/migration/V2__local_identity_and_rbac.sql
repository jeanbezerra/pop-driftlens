-- Additive migration: the existing V1 and its checksum stay unchanged.
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';

CREATE TABLE pop_driftlens_svc.auth_role (
 code text PRIMARY KEY, description text NOT NULL
);
CREATE TABLE pop_driftlens_svc.auth_permission (
 code text PRIMARY KEY, description text NOT NULL
);
CREATE TABLE pop_driftlens_svc.auth_role_permission (
 role_code text NOT NULL REFERENCES pop_driftlens_svc.auth_role(code),
 permission_code text NOT NULL REFERENCES pop_driftlens_svc.auth_permission(code),
 PRIMARY KEY (role_code, permission_code)
);
CREATE TABLE pop_driftlens_svc.auth_user (
 id uuid PRIMARY KEY,
 tenant_id uuid NOT NULL REFERENCES pop_driftlens_svc.tenant(id),
 username text NOT NULL CHECK (username ~ '^[a-z0-9][a-z0-9._@-]{2,99}$'),
 password_hash text NOT NULL,
 enabled boolean NOT NULL DEFAULT true,
 token_version bigint NOT NULL DEFAULT 0 CHECK (token_version >= 0),
 failed_attempts integer NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
 locked_until timestamptz,
 created_at timestamptz NOT NULL DEFAULT now(),
 CONSTRAINT uq_auth_user_tenant_id UNIQUE (tenant_id, id),
 CONSTRAINT uq_auth_user_username UNIQUE (tenant_id, username)
);
CREATE TABLE pop_driftlens_svc.auth_user_role (
 tenant_id uuid NOT NULL, user_id uuid NOT NULL,
 role_code text NOT NULL REFERENCES pop_driftlens_svc.auth_role(code),
 PRIMARY KEY (tenant_id, user_id, role_code),
 FOREIGN KEY (tenant_id, user_id) REFERENCES pop_driftlens_svc.auth_user(tenant_id, id)
);
CREATE TABLE pop_driftlens_svc.auth_user_environment (
 tenant_id uuid NOT NULL, user_id uuid NOT NULL, environment_id uuid NOT NULL,
 PRIMARY KEY (tenant_id, user_id, environment_id),
 FOREIGN KEY (tenant_id, user_id) REFERENCES pop_driftlens_svc.auth_user(tenant_id, id),
 FOREIGN KEY (tenant_id, environment_id)
  REFERENCES pop_driftlens_svc.provider_environment(tenant_id, id)
);
CREATE INDEX idx_auth_environment_grants
 ON pop_driftlens_svc.auth_user_environment (tenant_id, environment_id);

INSERT INTO pop_driftlens_svc.auth_role (code,description) VALUES
 ('READER','Read inventory and configuration'),
 ('OPERATOR','Read data and operate collections'),
 ('ADMIN','Administer the tenant and its users');
INSERT INTO pop_driftlens_svc.auth_permission (code,description) VALUES
 ('API_READ','Read service API'),
 ('COLLECTION_WRITE','Create and operate collections'),
 ('ENVIRONMENT_MANAGE','Register environments'),
 ('NORMALIZATION_MANAGE','Manage normalization policies'),
 ('ASSESSMENT_MANAGE','Manage and reprocess assessments'),
 ('DELETION_CONFIRM','Confirm deletion of inventory entities'),
 ('SECURITY_MANAGE','Manage tenant users and access'),
 ('OBSERVABILITY_READ','Read restricted actuator endpoints');
INSERT INTO pop_driftlens_svc.auth_role_permission (role_code,permission_code) VALUES
 ('READER','API_READ'), ('OPERATOR','API_READ'), ('OPERATOR','COLLECTION_WRITE');
INSERT INTO pop_driftlens_svc.auth_role_permission (role_code,permission_code)
 SELECT 'ADMIN',p.code FROM pop_driftlens_svc.auth_permission AS p;
