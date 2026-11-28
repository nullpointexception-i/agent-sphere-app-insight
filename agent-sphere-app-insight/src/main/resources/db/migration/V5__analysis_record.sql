-- Saved analysis records for the Ask Operations AI workspace.

CREATE TABLE IF NOT EXISTS insight_analysis (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    user_id             BIGINT,
    username            VARCHAR(128),
    question            VARCHAR(2000) NOT NULL,
    answer              TEXT,
    session_id          BIGINT,
    run_id              BIGINT,
    dataset_version_id  BIGINT,
    status              VARCHAR(20)  NOT NULL DEFAULT 'COMPLETED',
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_analysis_tenant_time
    ON insight_analysis (tenant_id, created_at DESC);
