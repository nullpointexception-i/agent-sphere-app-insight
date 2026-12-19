-- Add the monthly fulfillment definitions without reusing the legacy inventory balance metric.
INSERT INTO insight_metric_definition (
    tenant_id, pack_code, metric_code, name, unit, aggregation, formula, grain, time_basis,
    kind, version, status, delete_flag, department, definition, limitations, tags
)
SELECT binding.tenant_id, binding.pack_code, metric.code, metric.name, metric.unit,
       'RATIO', metric.formula, 'enterprise_month', 'business_month', metric.kind,
       '1.0.0', 'ACTIVE', FALSE, '仓储部', metric.definition, metric.limitations, metric.tags::jsonb
FROM insight_pack_binding binding
CROSS JOIN (VALUES
    ('INVENTORY_TURNOVER_DAYS', '库存周转天数', 'DAY',
     'ratio((sum(opening_inventory) + sum(closing_inventory)) * daysInMonth() / 2, metric(DIRECT_COST), 1)',
     'DERIVED', '期初与期末存货均值除以当月日均直接成本，按业务月自然日数折算',
     '企业口径；仅使用同一月度数据版本，直接成本为零时不可计算', '["库存", "履约"]'),
    ('PICKING_ACCURACY', '拣货准确率', 'RATIO',
     'ratio(sum(picking_lines) - sum(picking_error_lines), sum(picking_lines))',
     'REGISTERED', '1 减当月错误行数合计除以拣货行数合计，不平均各周准确率',
     '仅使用已选拣货明细，不重复累计总计行，拣货总行数为零时不可计算', '["拣货", "履约"]')
) AS metric(code, name, unit, formula, kind, definition, limitations, tags)
WHERE binding.pack_code = 'manufacturing' AND binding.status = 'ACTIVE' AND NOT binding.delete_flag
ON CONFLICT (tenant_id, pack_code, metric_code, version) WHERE NOT delete_flag DO NOTHING;
