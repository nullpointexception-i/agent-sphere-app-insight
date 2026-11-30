-- Immutable snapshots of plans before each feedback revision.
CREATE TABLE IF NOT EXISTS insight_plan_version (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT      NOT NULL,
    plan_id         BIGINT      NOT NULL,
    version         INTEGER     NOT NULL,
    snapshot        JSONB       NOT NULL,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_plan_version
    ON insight_plan_version (tenant_id, plan_id, version DESC);
