-- Saved what-if scenarios.

CREATE TABLE IF NOT EXISTS insight_scenario (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    dataset_version_id  BIGINT,
    name                VARCHAR(255) NOT NULL,
    assumptions         JSONB,
    result              JSONB,
    status              VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by          BIGINT,
    created_by_name     VARCHAR(128),
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_scenario_tenant
    ON insight_scenario (tenant_id, status);
