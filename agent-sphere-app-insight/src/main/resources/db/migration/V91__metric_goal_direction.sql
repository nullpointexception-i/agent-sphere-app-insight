-- Add an explicit good-direction to formal metric goals.
-- UPPER means the metric must stay at or below the target (lower is better);
-- LOWER means the metric must reach or exceed the target (higher is better).
-- Nullable: legacy goals without a direction keep behaving as before.
ALTER TABLE insight_metric_goal
    ADD COLUMN IF NOT EXISTS direction VARCHAR(8);

COMMENT ON COLUMN insight_metric_goal.direction IS
    'Goal direction: UPPER (ceiling, lower is better) or LOWER (floor, higher is better); null when unspecified.';
