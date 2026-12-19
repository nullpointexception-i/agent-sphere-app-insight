import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Checkbox,
  InputNumber,
  Space,
  Spin,
  Typography,
} from 'antd';
import type { CostRanking } from '@/services/costRanking';
import type { ExpenseRanking } from '@/services/expenseRanking';
import {
  DEFAULT_RANK_LIMIT,
  MAX_RANK_LIMIT,
  SALES_METRICS,
  type SalesDimension,
  type SalesRanking,
} from '@/services/salesRanking';

export function RankingSummary({
  rule,
  period,
}: {
  rule: SalesRanking | CostRanking | ExpenseRanking;
  period: string;
}) {
  const intl = useIntl();
  const prefix =
    rule.metricCode === 'DIRECT_COST'
      ? 'pages.reports.rank.cost'
      : rule.metricCode === 'VARIABLE_COST'
        ? 'pages.reports.rank.expense'
        : 'pages.reports.rank';
  return (
    <Typography.Text strong>
      {intl.formatMessage(
        { id: 'pages.reports.rank.top' },
        {
          period,
          dimension: intl.formatMessage({ id: `${prefix}.${rule.dimension}` }),
          metric: intl.formatMessage({ id: `${prefix}.${rule.metricCode}` }),
          limit: rule.limit,
        },
      )}
    </Typography.Text>
  );
}

interface Props {
  fields?: SalesDimension[] | null;
  rules: SalesRanking[];
  onChange: (rules: SalesRanking[]) => void;
}

export function RankingEditor({ fields, rules, onChange }: Props) {
  const intl = useIntl();
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.reports.rank.${key}` });
  if (fields === undefined) return <Spin size="small" />;
  const supported = rules.filter((rule) => fields?.includes(rule.dimension));
  return (
    <Space orientation="vertical" role="group" aria-label={t('title')}>
      <Typography.Text strong>{t('title')}</Typography.Text>
      {!fields?.length && (
        <Typography.Text type="secondary">
          {t(fields ? 'none' : 'loadFailed')}
        </Typography.Text>
      )}
      {fields?.map((dimension) => (
        <Space key={dimension} wrap size="large">
          {SALES_METRICS.map((metricCode) => {
            const rule = rules.find(
              (item) =>
                item.metricCode === metricCode && item.dimension === dimension,
            );
            const name = `${t(dimension)} · ${t(metricCode)}`;
            return (
              <Space key={metricCode}>
                <Checkbox
                  checked={!!rule}
                  onChange={() =>
                    onChange(
                      rule
                        ? rules.filter((item) => item !== rule)
                        : [
                            ...rules,
                            {
                              dimension,
                              metricCode,
                              limit: DEFAULT_RANK_LIMIT,
                            },
                          ],
                    )
                  }
                >
                  {name}
                </Checkbox>
                {rule && (
                  <InputNumber
                    aria-label={`${name} · ${t('limit')}`}
                    min={1}
                    max={MAX_RANK_LIMIT}
                    precision={0}
                    value={rule.limit}
                    onChange={(limit) => {
                      if (limit != null)
                        onChange(
                          rules.map((item) =>
                            item === rule ? { ...rule, limit } : item,
                          ),
                        );
                    }}
                  />
                )}
              </Space>
            );
          })}
        </Space>
      ))}
      {supported.length !== rules.length && (
        <Alert
          type="warning"
          title={t('unavailable')}
          action={
            <Button onClick={() => onChange(supported)}>{t('remove')}</Button>
          }
        />
      )}
    </Space>
  );
}
