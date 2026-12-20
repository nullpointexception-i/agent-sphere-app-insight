-- Retire the legacy metric registry after all current callers use pack results.
UPDATE insight_metric_definition
SET kind = 'LEGACY',
    status = 'LEGACY',
    updated_at = CURRENT_TIMESTAMP
WHERE pack_code = 'manufacturing'
  AND metric_code IN (
      'REV', 'GM', 'GMR', 'CONTRIB', 'OP', 'OTD', 'FPY', 'AR', 'AR_OVER',
      'AP', 'INV', 'CASH', 'PAYROLL', 'FERR', 'REWORK', 'COGS',
      'CONTRIB_RATE', 'OP_RATE', 'DUE_LINE_OTIF', 'DUE_ORDER_OTIF'
  )
  AND delete_flag = FALSE;

UPDATE insight_metric
SET status = 'LEGACY',
    updated_at = CURRENT_TIMESTAMP
WHERE code IN (
      'REV', 'GM', 'GMR', 'CONTRIB', 'OP', 'OTD', 'FPY', 'AR', 'AR_OVER',
      'AP', 'INV', 'CASH', 'PAYROLL', 'FERR', 'REWORK', 'COGS',
      'CONTRIB_RATE', 'OP_RATE', 'DUE_LINE_OTIF', 'DUE_ORDER_OTIF'
  )
  AND delete_flag = FALSE;
