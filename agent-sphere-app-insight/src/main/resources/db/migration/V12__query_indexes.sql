-- Query-path indexes for trace search and report comparisons.

CREATE INDEX IF NOT EXISTS idx_insight_dataset_row_data
    ON insight_dataset_row USING GIN (data jsonb_path_ops);

CREATE INDEX IF NOT EXISTS idx_insight_report_tenant_created
    ON insight_report (tenant_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_insight_finding_status
    ON insight_finding (tenant_id, status);
