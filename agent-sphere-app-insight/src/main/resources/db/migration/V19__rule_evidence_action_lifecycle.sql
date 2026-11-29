-- Rule definitions, richer evidence links, action lifecycle and report review.
CREATE TABLE IF NOT EXISTS insight_rule_definition (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    pack_code       VARCHAR(64)  NOT NULL,
    rule_code       VARCHAR(32)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    grain           VARCHAR(64),
    formula         VARCHAR(2000),
    owner_department VARCHAR(64),
    overlap_group   VARCHAR(64),
    version         VARCHAR(32)  NOT NULL DEFAULT '1.0.0',
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    delete_flag     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by      BIGINT,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_rule_definition
    ON insight_rule_definition (tenant_id, pack_code, rule_code, version)
    WHERE delete_flag = FALSE;

CREATE TABLE IF NOT EXISTS insight_rule_run (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    pack_code           VARCHAR(64)  NOT NULL,
    dataset_version_id  BIGINT,
    period              VARCHAR(16),
    status              VARCHAR(20)  NOT NULL DEFAULT 'COMPLETED',
    rule_count          INTEGER      NOT NULL DEFAULT 0,
    finding_count       INTEGER      NOT NULL DEFAULT 0,
    message             VARCHAR(1000),
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at         TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_rule_run_lookup
    ON insight_rule_run (tenant_id, pack_code, period);

ALTER TABLE insight_finding
    ADD COLUMN IF NOT EXISTS rule_version VARCHAR(32),
    ADD COLUMN IF NOT EXISTS owner_department VARCHAR(64),
    ADD COLUMN IF NOT EXISTS overlap_group VARCHAR(64),
    ADD COLUMN IF NOT EXISTS evidence_level VARCHAR(32),
    ADD COLUMN IF NOT EXISTS rule_snapshot JSONB;

ALTER TABLE insight_evidence
    ADD COLUMN IF NOT EXISTS object_type VARCHAR(64),
    ADD COLUMN IF NOT EXISTS object_key VARCHAR(256),
    ADD COLUMN IF NOT EXISTS recalculation JSONB;

ALTER TABLE insight_action
    ADD COLUMN IF NOT EXISTS decision_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    ADD COLUMN IF NOT EXISTS execution_status VARCHAR(20) NOT NULL DEFAULT 'NOT_STARTED',
    ADD COLUMN IF NOT EXISTS effect_status VARCHAR(20) NOT NULL DEFAULT 'UNVERIFIED',
    ADD COLUMN IF NOT EXISTS baseline_period VARCHAR(16),
    ADD COLUMN IF NOT EXISTS baseline_value NUMERIC(20, 6),
    ADD COLUMN IF NOT EXISTS target_period VARCHAR(16),
    ADD COLUMN IF NOT EXISTS target_value NUMERIC(20, 6),
    ADD COLUMN IF NOT EXISTS actual_value NUMERIC(20, 6),
    ADD COLUMN IF NOT EXISTS owner_department VARCHAR(64),
    ADD COLUMN IF NOT EXISTS source_type VARCHAR(32),
    ADD COLUMN IF NOT EXISTS closed_at TIMESTAMP;

ALTER TABLE insight_report
    ADD COLUMN IF NOT EXISTS review_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    ADD COLUMN IF NOT EXISTS reviewed_by BIGINT,
    ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS published_at TIMESTAMP;
