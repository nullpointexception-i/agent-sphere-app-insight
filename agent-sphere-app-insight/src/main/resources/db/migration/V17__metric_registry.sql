-- Versioned metric definitions and immutable result snapshots.
CREATE TABLE IF NOT EXISTS insight_metric_definition (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    pack_code       VARCHAR(64)  NOT NULL,
    metric_code     VARCHAR(64)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    unit            VARCHAR(32),
    aggregation     VARCHAR(32)  NOT NULL,
    formula         VARCHAR(2000),
    grain           VARCHAR(64),
    time_basis      VARCHAR(64),
    kind            VARCHAR(32)  NOT NULL DEFAULT 'REGISTERED',
    version         VARCHAR(32)  NOT NULL DEFAULT '1.0.0',
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_metric_definition
    ON insight_metric_definition (tenant_id, pack_code, metric_code, version)
    WHERE delete_flag = FALSE;

CREATE TABLE IF NOT EXISTS insight_metric_result (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    pack_code           VARCHAR(64)  NOT NULL,
    metric_code         VARCHAR(64)  NOT NULL,
    metric_version      VARCHAR(32)  NOT NULL,
    dataset_version_id  BIGINT,
    period              VARCHAR(16),
    as_of               DATE,
    scope_type          VARCHAR(32)  NOT NULL DEFAULT 'ALL',
    scope_key           VARCHAR(128),
    dimensions          JSONB,
    value               NUMERIC(24, 6),
    numerator           NUMERIC(24, 6),
    denominator         NUMERIC(24, 6),
    unit                VARCHAR(32),
    formula_snapshot    VARCHAR(2000),
    source_ref          JSONB,
    status              VARCHAR(20)  NOT NULL DEFAULT 'COMPUTED',
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_metric_result_lookup
    ON insight_metric_result (tenant_id, pack_code, metric_code, dataset_version_id, period);

CREATE INDEX IF NOT EXISTS idx_insight_metric_result_scope
    ON insight_metric_result (tenant_id, pack_code, scope_type, scope_key);
