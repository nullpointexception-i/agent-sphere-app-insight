-- Reviewed operations knowledge items.

CREATE TABLE IF NOT EXISTS insight_knowledge_item (
    id                     BIGSERIAL PRIMARY KEY,
    tenant_id              BIGINT       NOT NULL,
    title                  VARCHAR(255) NOT NULL,
    category               VARCHAR(64),
    department             VARCHAR(128),
    summary                VARCHAR(1000),
    content                TEXT,
    applicable_conditions  VARCHAR(2000),
    source_type            VARCHAR(32),
    source_id              BIGINT,
    status                 VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    version                INTEGER      NOT NULL DEFAULT 1,
    owner_id               BIGINT,
    owner_name             VARCHAR(128),
    reviewer_id            BIGINT,
    published_at           TIMESTAMP,
    delete_flag            BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at             TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at             TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_knowledge_tenant_status
    ON insight_knowledge_item (tenant_id, status);
