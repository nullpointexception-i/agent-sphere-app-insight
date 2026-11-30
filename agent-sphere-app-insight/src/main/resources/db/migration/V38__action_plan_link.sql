-- Actions can belong to a plan for three-way traceability.
ALTER TABLE insight_action ADD COLUMN IF NOT EXISTS plan_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_insight_action_plan
    ON insight_action (tenant_id, plan_id);
