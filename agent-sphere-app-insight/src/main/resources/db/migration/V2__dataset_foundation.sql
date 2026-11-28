-- Dataset, metric, finding, evidence and report foundation.

CREATE TABLE IF NOT EXISTS insight_datasource (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    name            VARCHAR(128) NOT NULL,
    source_type     VARCHAR(32)  NOT NULL,
    config          JSONB,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    remark          VARCHAR(500),
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    updated_by      BIGINT,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_datasource_tenant
    ON insight_datasource (tenant_id, status);

CREATE TABLE IF NOT EXISTS insight_dataset (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    datasource_id   BIGINT,
    name            VARCHAR(128) NOT NULL,
    entity          VARCHAR(64),
    grain           VARCHAR(128),
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    remark          VARCHAR(500),
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    updated_by      BIGINT,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_dataset_tenant
    ON insight_dataset (tenant_id, status);

CREATE TABLE IF NOT EXISTS insight_dataset_version (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    dataset_id      BIGINT       NOT NULL,
    version         VARCHAR(64)  NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    as_of           DATE,
    row_count       BIGINT       NOT NULL DEFAULT 0,
    file_hash       VARCHAR(128),
    remark          VARCHAR(500),
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_dataset_version
    ON insight_dataset_version (dataset_id, version)
    WHERE delete_flag = FALSE;

CREATE TABLE IF NOT EXISTS insight_table_mapping (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    dataset_version_id  BIGINT       NOT NULL,
    entity              VARCHAR(64)  NOT NULL,
    physical_table      VARCHAR(256) NOT NULL,
    key_fields          JSONB,
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS insight_field_mapping (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    dataset_version_id  BIGINT       NOT NULL,
    entity              VARCHAR(64)  NOT NULL,
    semantic_field      VARCHAR(128) NOT NULL,
    physical_column     VARCHAR(128) NOT NULL,
    data_type           VARCHAR(32),
    unit                VARCHAR(32),
    pii                 BOOLEAN      NOT NULL DEFAULT FALSE,
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS insight_metric (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    code            VARCHAR(64)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    unit            VARCHAR(32),
    aggregation     VARCHAR(32),
    grain           VARCHAR(128),
    source          VARCHAR(256),
    definition      VARCHAR(1000),
    limitations     VARCHAR(1000),
    version         VARCHAR(32)  NOT NULL DEFAULT '1.0',
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_metric_code
    ON insight_metric (tenant_id, code)
    WHERE delete_flag = FALSE;

CREATE TABLE IF NOT EXISTS insight_finding (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    dataset_version_id  BIGINT,
    rule_id             VARCHAR(32)  NOT NULL,
    period              VARCHAR(16)  NOT NULL,
    object_key          VARCHAR(128) NOT NULL,
    observed_value      NUMERIC(20, 6),
    baseline_value      NUMERIC(20, 6),
    amount_at_risk      NUMERIC(20, 6),
    status              VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    cause_status        VARCHAR(64)  NOT NULL DEFAULT 'UNCONFIRMED',
    explanation         VARCHAR(2000),
    follow_up           VARCHAR(2000),
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_finding_period
    ON insight_finding (tenant_id, period, rule_id);

CREATE TABLE IF NOT EXISTS insight_evidence (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    finding_id      BIGINT       NOT NULL,
    source_table    VARCHAR(256),
    source_key      JSONB,
    source_object   VARCHAR(256),
    query_ref       VARCHAR(64),
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_evidence_finding
    ON insight_evidence (finding_id);

CREATE TABLE IF NOT EXISTS insight_report (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    dataset_version_id  BIGINT,
    period              VARCHAR(16)  NOT NULL,
    scope               VARCHAR(128) NOT NULL,
    status              VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    json_body           JSONB,
    html_body           TEXT,
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by          BIGINT,
    created_by_name     VARCHAR(128),
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_report_period
    ON insight_report (tenant_id, period, scope);

CREATE TABLE IF NOT EXISTS insight_quality_check (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    dataset_version_id  BIGINT       NOT NULL,
    check_type          VARCHAR(64)  NOT NULL,
    status              VARCHAR(20)  NOT NULL,
    detail              JSONB,
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
