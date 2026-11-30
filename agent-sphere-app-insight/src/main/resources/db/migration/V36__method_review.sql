-- Analysis method publishing records who reviewed the version and when.
ALTER TABLE insight_analysis_method ADD COLUMN IF NOT EXISTS reviewed_by VARCHAR(128);
ALTER TABLE insight_analysis_method ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP;
