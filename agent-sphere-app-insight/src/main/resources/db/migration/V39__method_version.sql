-- Immutable snapshots of analysis methods taken before each revision.
CREATE TABLE IF NOT EXISTS insight_analysis_method_version (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT      NOT NULL,
    method_id       BIGINT      NOT NULL,
    version         INTEGER     NOT NULL,
    snapshot        JSONB       NOT NULL,
    created_by_name VARCHAR(128),
    created_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_analysis_method_version
    ON insight_analysis_method_version (tenant_id, method_id, version DESC);
