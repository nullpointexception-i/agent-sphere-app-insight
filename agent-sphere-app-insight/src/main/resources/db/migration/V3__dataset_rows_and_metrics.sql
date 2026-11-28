-- Imported dataset rows and executable metric registry.

CREATE TABLE IF NOT EXISTS insight_dataset_row (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT NOT NULL,
    dataset_version_id  BIGINT NOT NULL,
    row_no              INTEGER NOT NULL,
    data                JSONB NOT NULL,
    delete_flag         BOOLEAN NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_insight_dataset_row_version
    ON insight_dataset_row (dataset_version_id, row_no);

ALTER TABLE insight_metric
    ADD COLUMN IF NOT EXISTS numerator_field VARCHAR(128);

ALTER TABLE insight_metric
    ADD COLUMN IF NOT EXISTS denominator_field VARCHAR(128);

INSERT INTO insight_metric (
    tenant_id, code, name, unit, aggregation, grain, source, definition,
    limitations, version, status
)
SELECT 0, 'REV', 'Net revenue', 'CNY', 'SUM', 'row', 'net_revenue',
       'Sum of net_revenue', 'Requires a mapped net_revenue column', '1.0', 'ACTIVE'
WHERE NOT EXISTS (
    SELECT 1 FROM insight_metric
    WHERE tenant_id = 0 AND code = 'REV' AND delete_flag = FALSE
);

INSERT INTO insight_metric (
    tenant_id, code, name, unit, aggregation, grain, source, definition,
    limitations, version, status
)
SELECT 0, 'GM', 'Gross profit', 'CNY', 'SUM', 'row', 'gross_profit',
       'Sum of gross_profit', 'Requires a mapped gross_profit column', '1.0', 'ACTIVE'
WHERE NOT EXISTS (
    SELECT 1 FROM insight_metric
    WHERE tenant_id = 0 AND code = 'GM' AND delete_flag = FALSE
);

INSERT INTO insight_metric (
    tenant_id, code, name, unit, aggregation, grain, source, definition,
    limitations, version, status
)
SELECT 0, 'CONTRIB', 'Order contribution', 'CNY', 'SUM', 'row', 'contribution',
       'Sum of contribution', 'Requires a mapped contribution column', '1.0', 'ACTIVE'
WHERE NOT EXISTS (
    SELECT 1 FROM insight_metric
    WHERE tenant_id = 0 AND code = 'CONTRIB' AND delete_flag = FALSE
);

INSERT INTO insight_metric (
    tenant_id, code, name, unit, aggregation, grain, source, definition,
    limitations, version, status, numerator_field, denominator_field
)
SELECT 0, 'OTD', 'On-time delivery rate', 'RATIO', 'RATIO', 'row', NULL,
       'on_time / delivered', 'Requires mapped on_time and delivered columns',
       '1.0', 'ACTIVE', 'on_time', 'delivered'
WHERE NOT EXISTS (
    SELECT 1 FROM insight_metric
    WHERE tenant_id = 0 AND code = 'OTD' AND delete_flag = FALSE
);
