-- Add the two paid-sales definitions to active bindings without replacing existing versions.
INSERT INTO insight_metric_definition (
    tenant_id, pack_code, metric_code, name, unit, aggregation, formula, grain,
    time_basis, kind, version, status, delete_flag, department, definition, limitations, tags
)
SELECT binding.tenant_id, binding.pack_code, metric.code, metric.name, metric.unit, 'RATIO',
       metric.formula, metric.grain, 'business_date', 'REGISTERED', '1.0.0', 'ACTIVE', FALSE,
       '销售板块', metric.definition, metric.limitations, metric.tags::jsonb
FROM insight_pack_binding binding
CROSS JOIN (VALUES
    ('REPURCHASE_RATE', '复购率（用户）', 'RATIO',
     'ratio(countRepeatBuyers(), countDistinctPaid(user_id))', 'user',
     '当月至少有两笔不同支付订单的用户数除以当月去重付费用户数',
     '同一订单多个商品行只计一单；全额退款仍计一次支付', '["复购", "销售"]'),
    ('SKU_AVG_CONTRIBUTION', 'SKU 平均贡献', 'CNY/SKU',
     'ratio(sumPaid(gross_gmv) - sumPaid(refund_amount), countDistinctPaid(product_code), 2)', 'product',
     '含税 GMV 扣减退款后除以当月支付订单中按产品编码去重的动销 SKU 数',
     '不计仅上架未成交商品；平均贡献不是单品利润', '["动销", "销售"]')
) AS metric(code, name, unit, formula, grain, definition, limitations, tags)
WHERE binding.pack_code = 'manufacturing' AND binding.status = 'ACTIVE' AND NOT binding.delete_flag
ON CONFLICT (tenant_id, pack_code, metric_code, version) WHERE delete_flag = FALSE DO NOTHING;
