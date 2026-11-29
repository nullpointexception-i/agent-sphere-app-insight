-- Monthly benchmarks used by metric comparisons.
CREATE TABLE IF NOT EXISTS insight_metric_benchmark (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT        NOT NULL,
    metric_code     VARCHAR(64)   NOT NULL,
    scope_type      VARCHAR(16)   NOT NULL DEFAULT 'ALL',
    scope_key       VARCHAR(64),
    benchmark_type  VARCHAR(16)   NOT NULL,
    name            VARCHAR(128)  NOT NULL,
    value           NUMERIC(24,6),
    source          VARCHAR(255),
    start_period    VARCHAR(16)   NOT NULL,
    end_period      VARCHAR(16),
    status          VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE',
    delete_flag     BOOLEAN       NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_metric_benchmark_metric
    ON insight_metric_benchmark (tenant_id, metric_code, start_period);
