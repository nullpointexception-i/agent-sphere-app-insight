-- Report templates and report snapshots.

CREATE TABLE IF NOT EXISTS insight_report_template (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    name            VARCHAR(255) NOT NULL,
    scope           VARCHAR(128) NOT NULL DEFAULT 'ALL',
    sections        JSONB,
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    version         INTEGER      NOT NULL DEFAULT 1,
    remark          VARCHAR(500),
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_report_template_tenant
    ON insight_report_template (tenant_id, scope, status);

ALTER TABLE insight_report
    ADD COLUMN IF NOT EXISTS template_id BIGINT;

ALTER TABLE insight_report
    ADD COLUMN IF NOT EXISTS template_name VARCHAR(255);

ALTER TABLE insight_report
    ADD COLUMN IF NOT EXISTS template_version INTEGER;

ALTER TABLE insight_report
    ADD COLUMN IF NOT EXISTS section_codes JSONB;
