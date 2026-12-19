-- Reviewed sales imports retain the layout rule separately from the actual workbook totals.
ALTER TABLE insight_import_file
    ADD COLUMN sales_mapping JSONB,
    ADD COLUMN sales_summary JSONB;

CREATE INDEX idx_insight_import_file_sales_layout
    ON insight_import_file (tenant_id, (sales_mapping ->> 'sheet'), id DESC)
    WHERE sales_mapping IS NOT NULL AND status = 'SUCCEEDED' AND delete_flag = FALSE;
