-- Plans can be traced back to the finding that triggered them.
ALTER TABLE insight_plan ADD COLUMN IF NOT EXISTS finding_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_insight_plan_finding
    ON insight_plan (tenant_id, finding_id);
