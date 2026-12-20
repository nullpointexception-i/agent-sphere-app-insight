-- Register budget attainment metrics against the confirmed monthly budget source.
INSERT INTO insight_metric_definition (
    tenant_id, pack_code, metric_code, name, unit, aggregation, formula, grain, time_basis,
    kind, version, status, delete_flag, department, definition, limitations, tags
)
SELECT binding.tenant_id, binding.pack_code, metric.code, metric.name, metric.unit,
       metric.aggregation, metric.formula, metric.grain, 'business_month', metric.kind,
       '1.0.0', 'ACTIVE', FALSE, '财务部', metric.definition, metric.limitations, metric.tags::jsonb
FROM insight_pack_binding binding
CROSS JOIN (VALUES
    ('SALES_REVENUE_ATTAINMENT', '销售业绩达成率', 'RATIO', 'RATIO',
     'ratio(metric(SALES_REVENUE), target(SALES_REVENUE))', 'enterprise_month', 'DERIVED',
     '营业收入除以同月预算收入目标',
     '预算目标缺失、冲突或非正时不可计算；正目标下实际为零正常显示 0%', '["预算", "收入"]'),
    ('OPERATING_PROFIT_ATTAINMENT', '经营利润达成率', 'RATIO', 'RATIO',
     'ratio(metric(OPERATING_PROFIT), target(OPERATING_PROFIT))', 'enterprise_month', 'DERIVED',
     '经营利润除以同月预算利润目标',
     '预算目标缺失、冲突或非正时不可计算；正目标下实际为零正常显示 0%', '["预算", "利润"]')
) AS metric(code, name, unit, aggregation, formula, grain, kind, definition, limitations, tags)
WHERE binding.pack_code = 'manufacturing' AND binding.status = 'ACTIVE' AND NOT binding.delete_flag
ON CONFLICT (tenant_id, pack_code, metric_code, version) WHERE NOT delete_flag DO NOTHING;
