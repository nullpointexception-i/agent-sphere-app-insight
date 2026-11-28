-- Accounts receivable metric and quality indexes.

INSERT INTO insight_metric (
    tenant_id, code, name, unit, aggregation, grain, source, definition,
    limitations, version, status
)
SELECT 0, 'AR', 'Accounts receivable', 'CNY', 'SUM', 'row', 'receivable_amount',
       'Sum of receivable_amount', 'Requires a mapped receivable_amount column',
       '1.0', 'ACTIVE'
WHERE NOT EXISTS (
    SELECT 1 FROM insight_metric
    WHERE tenant_id = 0 AND code = 'AR' AND delete_flag = FALSE
);

CREATE INDEX IF NOT EXISTS idx_insight_quality_version
    ON insight_quality_check (dataset_version_id, check_type);
