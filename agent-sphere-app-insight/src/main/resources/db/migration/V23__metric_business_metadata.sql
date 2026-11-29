-- Business metadata for pack metric definitions.
ALTER TABLE insight_metric_definition
    ADD COLUMN IF NOT EXISTS department VARCHAR(64),
    ADD COLUMN IF NOT EXISTS definition TEXT,
    ADD COLUMN IF NOT EXISTS limitations TEXT,
    ADD COLUMN IF NOT EXISTS tags JSONB;
