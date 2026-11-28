-- Budget targets by year, department and metric.

CREATE TABLE IF NOT EXISTS insight_budget (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    budget_year     INTEGER      NOT NULL,
    department      VARCHAR(128) NOT NULL DEFAULT 'ALL',
    metric_code     VARCHAR(64)  NOT NULL,
    target_value    NUMERIC(20, 6),
    version         INTEGER      NOT NULL DEFAULT 1,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    remark          VARCHAR(500),
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_budget_tenant
    ON insight_budget (tenant_id, budget_year, status);
