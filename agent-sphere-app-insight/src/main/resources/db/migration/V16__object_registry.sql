-- Semantic object registry. Physical facts stay in landing/mart tables; this catalog
-- describes object grain, keys, source and temporal rules for tracing.
CREATE TABLE IF NOT EXISTS insight_object_type (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    pack_code       VARCHAR(64)  NOT NULL,
    type_code       VARCHAR(64)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    grain           VARCHAR(64),
    key_fields      JSONB,
    temporal_rule   VARCHAR(64),
    source_table    VARCHAR(256),
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_object_type
    ON insight_object_type (tenant_id, pack_code, type_code)
    WHERE delete_flag = FALSE;

CREATE TABLE IF NOT EXISTS insight_object_ref (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    pack_code       VARCHAR(64)  NOT NULL,
    type_code       VARCHAR(64)  NOT NULL,
    object_key      VARCHAR(256) NOT NULL,
    display_name    VARCHAR(256),
    source_table    VARCHAR(256),
    source_key      JSONB,
    as_of           DATE,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_object_ref
    ON insight_object_ref (tenant_id, pack_code, type_code, object_key)
    WHERE delete_flag = FALSE;

CREATE INDEX IF NOT EXISTS idx_insight_object_ref_lookup
    ON insight_object_ref (tenant_id, pack_code, type_code, object_key);

CREATE TABLE IF NOT EXISTS insight_object_link (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    pack_code       VARCHAR(64)  NOT NULL,
    relation_code   VARCHAR(64)  NOT NULL,
    from_type       VARCHAR(64)  NOT NULL,
    from_key        VARCHAR(256) NOT NULL,
    to_type         VARCHAR(64)  NOT NULL,
    to_key          VARCHAR(256) NOT NULL,
    source_table    VARCHAR(256),
    valid_from      DATE,
    valid_to        DATE,
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_object_link_from
    ON insight_object_link (tenant_id, pack_code, from_type, from_key);

CREATE INDEX IF NOT EXISTS idx_insight_object_link_to
    ON insight_object_link (tenant_id, pack_code, to_type, to_key);
