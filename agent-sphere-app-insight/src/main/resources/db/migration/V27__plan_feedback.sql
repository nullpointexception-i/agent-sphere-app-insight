-- Plans record the actual outcome and feedback note once the period is reviewed.
ALTER TABLE insight_plan ADD COLUMN IF NOT EXISTS actual VARCHAR(2000);
ALTER TABLE insight_plan ADD COLUMN IF NOT EXISTS feedback_note VARCHAR(2000);
ALTER TABLE insight_plan ADD COLUMN IF NOT EXISTS feedback_at TIMESTAMP;
