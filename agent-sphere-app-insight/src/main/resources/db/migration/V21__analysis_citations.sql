-- Tool trace and citations for saved analysis runs.
ALTER TABLE insight_analysis
    ADD COLUMN IF NOT EXISTS tool_calls JSONB,
    ADD COLUMN IF NOT EXISTS citations JSONB;
