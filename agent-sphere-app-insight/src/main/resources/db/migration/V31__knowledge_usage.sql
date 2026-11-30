-- Tracks how knowledge items are reused in analyses and reports.
CREATE TABLE IF NOT EXISTS insight_knowledge_usage (
    id           BIGSERIAL PRIMARY KEY,
    tenant_id    BIGINT      NOT NULL,
    knowledge_id BIGINT      NOT NULL,
    user_id      BIGINT,
    user_name    VARCHAR(128),
    scene        VARCHAR(32) NOT NULL,
    created_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_knowledge_usage
    ON insight_knowledge_usage (tenant_id, knowledge_id, created_at);
