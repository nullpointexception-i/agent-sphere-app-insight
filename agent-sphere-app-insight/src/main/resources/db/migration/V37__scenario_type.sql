-- Scenario type distinguishes joint, quote, customer and target-path workspaces.
ALTER TABLE insight_scenario ADD COLUMN IF NOT EXISTS scenario_type VARCHAR(32);
