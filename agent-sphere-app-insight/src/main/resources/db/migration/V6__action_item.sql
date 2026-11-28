-- Action items created from findings or manually.

CREATE TABLE IF NOT EXISTS insight_action (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL,
    finding_id          BIGINT,
    dataset_version_id  BIGINT,
    title               VARCHAR(255) NOT NULL,
    owner               VARCHAR(128),
    due_date            DATE,
    measure             VARCHAR(2000),
    status              VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    evidence_note       VARCHAR(2000),
    verification        VARCHAR(2000),
    delete_flag         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by          BIGINT,
    created_by_name     VARCHAR(128),
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_action_tenant_status
    ON insight_action (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_insight_action_finding
    ON insight_action (finding_id);
