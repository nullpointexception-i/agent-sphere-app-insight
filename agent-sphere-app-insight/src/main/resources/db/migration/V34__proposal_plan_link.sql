-- A proposal can be converted into an executable plan; keep the link for traceability.
ALTER TABLE insight_proposal ADD COLUMN IF NOT EXISTS plan_id BIGINT;
