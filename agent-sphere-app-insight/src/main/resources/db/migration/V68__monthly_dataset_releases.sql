-- A confirmed monthly version references complete, immutable source versions in the mart.
-- Zero is the first release's predecessor. A predecessor can have at most one successor.
ALTER TABLE insight_dataset_version
    ADD COLUMN monthly_base BIGINT,
    ADD COLUMN monthly_sources JSONB,
    ADD CONSTRAINT ck_monthly_release CHECK (
        (monthly_base IS NULL AND monthly_sources IS NULL) OR
        (monthly_base IS NOT NULL AND monthly_base >= 0 AND monthly_sources IS NOT NULL
            AND jsonb_typeof(monthly_sources) = 'array' AND jsonb_array_length(monthly_sources) > 0
            AND as_of IS NOT NULL AND EXTRACT(DAY FROM as_of) = 1 AND status = 'PUBLISHED'));

CREATE UNIQUE INDEX uk_monthly_release_successor
    ON insight_dataset_version (tenant_id, as_of, monthly_base)
    WHERE monthly_base IS NOT NULL AND delete_flag = FALSE;

CREATE INDEX idx_monthly_import_source
    ON insight_import_result (tenant_id, dataset_version_id)
    WHERE delete_flag = FALSE AND status = 'SUCCEEDED';
