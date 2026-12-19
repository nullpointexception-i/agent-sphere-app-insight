-- Install distinct definitions on active bindings without changing historical COGS or GMR.
INSERT INTO insight_metric_definition (
    tenant_id, pack_code, metric_code, name, unit, aggregation, formula, grain, time_basis,
    kind, version, status, delete_flag, department, definition, limitations, tags
)
SELECT binding.tenant_id, binding.pack_code, metric.code, metric.name, metric.unit,
       metric.aggregation, metric.formula, metric.grain, 'business_month', metric.kind,
       '1.0.0', 'ACTIVE', FALSE, metric.department, metric.definition, metric.limitations, metric.tags::jsonb
FROM insight_pack_binding binding
CROSS JOIN (VALUES
    ('DIRECT_COST', '直接成本 COGS', 'CNY', 'SUM',
     'sum(material_cost) + sum(labor_cost) + sum(manufacturing_overhead)',
     'product', 'REGISTERED', '制造部',
     '按业务月汇总制造成本表中的材料成本、人工成本和制造费用',
     '仅取已选版本的明细，不累计合计行或合计列，不采用销售成本', '["成本", "制造"]'),
    ('GROSS_MARGIN', '毛利率', 'RATIO', 'RATIO',
     'ratio(metric(SALES_REVENUE) - metric(DIRECT_COST), metric(SALES_REVENUE))',
     'enterprise_month', 'DERIVED', '财务部',
     '营业收入减直接成本后除以营业收入，收入按支付订单去税取整到元',
     '企业口径；仅使用同一月度数据版本，营业收入为零时不可计算', '["毛利率", "成本"]')
) AS metric(code, name, unit, aggregation, formula, grain, kind, department, definition, limitations, tags)
WHERE binding.pack_code = 'manufacturing' AND binding.status = 'ACTIVE' AND NOT binding.delete_flag
ON CONFLICT (tenant_id, pack_code, metric_code, version) WHERE NOT delete_flag DO NOTHING;
