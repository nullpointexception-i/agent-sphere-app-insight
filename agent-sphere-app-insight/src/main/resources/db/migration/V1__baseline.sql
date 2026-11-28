-- Baseline schema for the operations analysis application.
-- Business tables are added by later migrations; this file only creates the shared foundation.

CREATE TABLE IF NOT EXISTS insight_tenant_config (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    config_key      VARCHAR(128) NOT NULL,
    config_value    JSONB,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    remark          VARCHAR(500),
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      VARCHAR(64),
    created_by_name VARCHAR(128),
    updated_by      VARCHAR(64),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_tenant_config
    ON insight_tenant_config (tenant_id, config_key)
    WHERE delete_flag = FALSE;

CREATE TABLE IF NOT EXISTS insight_audit_log (
    id          BIGSERIAL PRIMARY KEY,
    tenant_id   BIGINT       NOT NULL,
    user_id     BIGINT,
    username    VARCHAR(128),
    action      VARCHAR(64)  NOT NULL,
    object_type VARCHAR(64),
    object_id   VARCHAR(128),
    detail      JSONB,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_audit_tenant_time
    ON insight_audit_log (tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS insight_job (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    type            VARCHAR(64)  NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    payload         JSONB,
    progress        INTEGER      NOT NULL DEFAULT 0,
    message         VARCHAR(1000),
    idempotency_key VARCHAR(256),
    locked_by       VARCHAR(128),
    locked_until    TIMESTAMP,
    attempts        INTEGER      NOT NULL DEFAULT 0,
    max_attempts    INTEGER      NOT NULL DEFAULT 3,
    error_message   VARCHAR(2000),
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at      TIMESTAMP,
    finished_at     TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_job_idempotency
    ON insight_job (idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_insight_job_queue
    ON insight_job (status, id);
