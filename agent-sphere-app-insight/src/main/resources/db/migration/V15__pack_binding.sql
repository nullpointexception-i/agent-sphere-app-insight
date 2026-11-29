-- Tenant binding to an industry pack version. Manifest content is classpath-owned;
-- the binding records which pack/version a tenant uses and optional tenant overrides.
CREATE TABLE IF NOT EXISTS insight_pack_binding (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    pack_code       VARCHAR(64)  NOT NULL,
    pack_version    VARCHAR(64)  NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    config          JSONB,
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    updated_by      BIGINT,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_pack_binding_tenant_pack
    ON insight_pack_binding (tenant_id, pack_code)
    WHERE delete_flag = FALSE;

CREATE INDEX IF NOT EXISTS idx_insight_pack_binding_tenant
    ON insight_pack_binding (tenant_id, status);
