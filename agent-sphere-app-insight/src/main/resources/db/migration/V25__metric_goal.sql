-- Business goals for pack metrics.
CREATE TABLE IF NOT EXISTS insight_metric_goal (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT        NOT NULL,
    metric_code     VARCHAR(64)   NOT NULL,
    period          VARCHAR(16)   NOT NULL,
    department      VARCHAR(64),
    target_value    NUMERIC(24,6) NOT NULL,
    unit            VARCHAR(16),
    source          VARCHAR(32),
    status          VARCHAR(16)   NOT NULL DEFAULT 'DRAFT',
    approved_by     BIGINT,
    approved_at     TIMESTAMP,
    delete_flag     BOOLEAN       NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_metric_goal_period
    ON insight_metric_goal (tenant_id, period, metric_code);
