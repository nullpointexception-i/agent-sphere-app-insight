-- Analysis methods describe the problem, data, output and human review steps.
ALTER TABLE insight_analysis_method ADD COLUMN IF NOT EXISTS problem VARCHAR(1000);
ALTER TABLE insight_analysis_method ADD COLUMN IF NOT EXISTS data_scope VARCHAR(1000);
ALTER TABLE insight_analysis_method ADD COLUMN IF NOT EXISTS output VARCHAR(1000);
ALTER TABLE insight_analysis_method ADD COLUMN IF NOT EXISTS human_review VARCHAR(1000);
