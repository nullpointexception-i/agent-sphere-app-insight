-- Keep pre-delivery manufacturing metrics available for historical snapshots only.
UPDATE insight_metric_definition
SET kind = 'LEGACY',
    updated_at = CURRENT_TIMESTAMP
WHERE pack_code = 'manufacturing'
  AND metric_code IN (
      'REV', 'GM', 'GMR', 'CONTRIB', 'OP', 'OTD', 'FPY', 'AR', 'AR_OVER',
      'AP', 'INV', 'CASH', 'PAYROLL', 'FERR', 'REWORK', 'COGS',
      'CONTRIB_RATE', 'OP_RATE', 'DUE_LINE_OTIF', 'DUE_ORDER_OTIF'
  )
  AND delete_flag = FALSE
  AND COALESCE(kind, '') <> 'LEGACY';

-- Prevent the legacy metric endpoint from calculating the old definitions again.
UPDATE insight_metric
SET status = 'LEGACY',
    updated_at = CURRENT_TIMESTAMP
WHERE code IN (
    'REV', 'GM', 'GMR', 'CONTRIB', 'OP', 'OTD', 'FPY', 'AR', 'AR_OVER',
    'AP', 'INV', 'CASH', 'PAYROLL', 'FERR', 'REWORK', 'COGS',
    'CONTRIB_RATE', 'OP_RATE', 'DUE_LINE_OTIF', 'DUE_ORDER_OTIF'
  )
  AND delete_flag = FALSE
  AND COALESCE(status, '') <> 'LEGACY';
