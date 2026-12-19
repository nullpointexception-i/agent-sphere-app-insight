-- Register the monthly ledger formulas without replacing historical operating profit snapshots.
INSERT INTO insight_metric_definition (
    tenant_id, pack_code, metric_code, name, unit, aggregation, formula, grain, time_basis,
    kind, version, status, delete_flag, department, definition, limitations, tags
)
SELECT binding.tenant_id, binding.pack_code, metric.code, metric.name, metric.unit,
       metric.aggregation, metric.formula, metric.grain, 'business_month', metric.kind,
       '1.0.0', 'ACTIVE', FALSE, '财务部', metric.definition, metric.limitations, metric.tags::jsonb
FROM insight_pack_binding binding
CROSS JOIN (VALUES
    ('VARIABLE_COST', '可变成本', 'CNY', 'SUM',
     'sum(platform_fee) + sum(promotion_fee) + sum(packaging_fee) + sum(logistics_fee) + sum(after_sales_expense) + sum(selling_expense)',
     'expense_subject', 'REGISTERED', '费用明细中的平台扣费、推广投流、包装、物流、售后和销售费用合计',
     '不含管理费用和合计行；售后服务表仅用于核对，不参与加总', '["可变成本", "费用"]'),
    ('EXPENSE_RATE', '费用率', 'RATIO', 'RATIO',
     'ratio(metric(VARIABLE_COST), metric(SALES_REVENUE))',
     'enterprise_month', 'DERIVED', '可变成本除以营业收入',
     '收入按支付订单去税取整到元；收入为零时不可计算', '["费用率", "费用"]'),
    ('OPERATING_PROFIT', '经营利润', 'CNY', 'SUM',
     'metric(SALES_REVENUE) - metric(DIRECT_COST) - metric(VARIABLE_COST) - sum(management_expense)',
     'enterprise_month', 'DERIVED', '营业收入减直接成本、可变成本和管理费用',
     '只采用同月已确认组合，不额外扣除研发费用；管理费用缺失时待取数', '["经营利润", "费用"]')
) AS metric(code, name, unit, aggregation, formula, grain, kind, definition, limitations, tags)
WHERE binding.pack_code = 'manufacturing' AND binding.status = 'ACTIVE' AND NOT binding.delete_flag
ON CONFLICT (tenant_id, pack_code, metric_code, version) WHERE NOT delete_flag DO NOTHING;
