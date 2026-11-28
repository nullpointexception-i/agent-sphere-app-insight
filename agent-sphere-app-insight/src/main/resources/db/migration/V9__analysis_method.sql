-- Reviewed analysis methods exposed as reusable skills.

CREATE TABLE IF NOT EXISTS insight_analysis_method (
    id                    BIGSERIAL PRIMARY KEY,
    tenant_id             BIGINT       NOT NULL,
    name                  VARCHAR(255) NOT NULL,
    category              VARCHAR(64),
    description           VARCHAR(1000),
    steps                 JSONB,
    applicable_scope      VARCHAR(1000),
    evidence_requirements VARCHAR(1000),
    status                VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    version               INTEGER      NOT NULL DEFAULT 1,
    delete_flag           BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by            BIGINT,
    created_by_name       VARCHAR(128),
    created_at            TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_analysis_method_tenant
    ON insight_analysis_method (tenant_id, status);
