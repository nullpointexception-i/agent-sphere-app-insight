-- User-scoped metric favorites.
CREATE TABLE IF NOT EXISTS insight_metric_favorite (
    id          BIGSERIAL PRIMARY KEY,
    tenant_id   BIGINT      NOT NULL,
    user_id     BIGINT      NOT NULL,
    metric_code VARCHAR(64) NOT NULL,
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, user_id, metric_code)
);

CREATE INDEX IF NOT EXISTS idx_insight_metric_favorite_user
    ON insight_metric_favorite (tenant_id, user_id);
