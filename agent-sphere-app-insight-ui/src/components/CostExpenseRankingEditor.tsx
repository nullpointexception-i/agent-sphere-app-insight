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
import {
  type CostDimension,
  type CostRanking,
  DEFAULT_COST_RANK_LIMIT,
  MAX_COST_RANK_LIMIT,
} from '@/services/costRanking';
import {
  DEFAULT_EXPENSE_RANK_LIMIT,
  type ExpenseDimension,
  type ExpenseRanking,
  MAX_EXPENSE_RANK_LIMIT,
} from '@/services/expenseRanking';

type Props =
  | {
      kind: 'cost';
      fields?: CostDimension[] | null;
      rules: CostRanking[];
      onChange: (rules: CostRanking[]) => void;
    }
  | {
      kind: 'expense';
      fields?: ExpenseDimension[] | null;
      rules: ExpenseRanking[];
      onChange: (rules: ExpenseRanking[]) => void;
    };

export function CostExpenseRankingEditor(props: Props) {
  return props.kind === 'cost' ? (
    <CostEditor
      fields={props.fields}
      rules={props.rules}
      onChange={props.onChange}
    />
  ) : (
    <ExpenseEditor
      fields={props.fields}
      rules={props.rules}
      onChange={props.onChange}
    />
  );
}

function CostEditor({
  fields,
  rules,
  onChange,
}: {
  fields?: CostDimension[] | null;
  rules: CostRanking[];
  onChange: (rules: CostRanking[]) => void;
}) {
  const intl = useIntl();
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.reports.rank.cost.${key}` });
  if (fields === undefined) return <Spin size="small" />;
  const available = fields ?? [];
  const dimension: CostDimension = 'product_code';
  const metricCode = 'DIRECT_COST' as const;
  const rule = rules.find(
    (item) => item.dimension === dimension && item.metricCode === metricCode,
  );
  const supported = rules.filter((item) => available.includes(item.dimension));
  const name = `${t(dimension)} · ${t(metricCode)}`;
  return (
    <Space orientation="vertical" role="group" aria-label={t('title')}>
      <Typography.Text strong>{t('title')}</Typography.Text>
      {!available.length && (
        <Typography.Text type="secondary">{t('none')}</Typography.Text>
      )}
      {available.includes(dimension) && (
        <Space wrap size="large">
          <Checkbox
            checked={!!rule}
            onChange={() =>
              onChange(
                rule
                  ? rules.filter((item) => item !== rule)
                  : [{ dimension, metricCode, limit: DEFAULT_COST_RANK_LIMIT }],
              )
            }
          >
            {name}
          </Checkbox>
          {rule && (
            <InputNumber
              aria-label={`${name} · ${t('limit')}`}
              min={1}
              max={MAX_COST_RANK_LIMIT}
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
      )}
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

function ExpenseEditor({
  fields,
  rules,
  onChange,
}: {
  fields?: ExpenseDimension[] | null;
  rules: ExpenseRanking[];
  onChange: (rules: ExpenseRanking[]) => void;
}) {
  const intl = useIntl();
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.reports.rank.expense.${key}` });
  if (fields === undefined) return <Spin size="small" />;
  const available = fields ?? [];
  const dimension: ExpenseDimension = 'expense_category';
  const metricCode = 'VARIABLE_COST' as const;
  const rule = rules.find(
    (item) => item.dimension === dimension && item.metricCode === metricCode,
  );
  const supported = rules.filter((item) => available.includes(item.dimension));
  const name = `${t(dimension)} · ${t(metricCode)}`;
  return (
    <Space orientation="vertical" role="group" aria-label={t('title')}>
      <Typography.Text strong>{t('title')}</Typography.Text>
      {!available.length && (
        <Typography.Text type="secondary">{t('none')}</Typography.Text>
      )}
      {available.includes(dimension) && (
        <Space wrap size="large">
          <Checkbox
            checked={!!rule}
            onChange={() =>
              onChange(
                rule
                  ? rules.filter((item) => item !== rule)
                  : [
                      {
                        dimension,
                        metricCode,
                        limit: DEFAULT_EXPENSE_RANK_LIMIT,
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
              max={MAX_EXPENSE_RANK_LIMIT}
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
      )}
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
