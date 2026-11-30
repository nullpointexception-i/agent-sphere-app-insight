-- Per-user favourites for knowledge items.
CREATE TABLE IF NOT EXISTS insight_knowledge_favorite (
    id           BIGSERIAL PRIMARY KEY,
    tenant_id    BIGINT    NOT NULL,
    knowledge_id BIGINT    NOT NULL,
    user_id      BIGINT    NOT NULL,
    created_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_insight_knowledge_favorite
    ON insight_knowledge_favorite (tenant_id, knowledge_id, user_id);
