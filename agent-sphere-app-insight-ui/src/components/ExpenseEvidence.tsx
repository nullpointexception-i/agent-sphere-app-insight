import { useIntl } from '@umijs/max';
import { Alert, Button, Flex, Modal, Spin, Table, Typography } from 'antd';
import { useEffect, useState } from 'react';
import {
  type ExpenseRow,
  type ExpenseRows,
  getExpenseRows,
  MetricResultConflict,
  type PackMetricResult,
  SERVICE_FEE,
} from '@/services/insight';

const PREFIX = 'pages.metrics.expense.';
const PROFIT = 'OPERATING_PROFIT';
const RATE = 'EXPENSE_RATE';
const VARIABLE = 'VARIABLE_COST';
const REVENUE = 'metric(SALES_REVENUE)';
const DIRECT = 'metric(DIRECT_COST)';
const COST = 'metric(VARIABLE_COST)';
const MANAGEMENT = 'management_expense';
const DIFFERENCE = 'after_sales_difference';
const VARIABLE_ITEMS = [
  'platform_fee',
  'promotion_fee',
  'packaging_fee',
  'logistics_fee',
  'after_sales_expense',
  'selling_expense',
];
const RECORDS = new Set([...VARIABLE_ITEMS, MANAGEMENT, SERVICE_FEE]);
const LABELS = new Map([
  [REVENUE, 'pages.metrics.cost.revenue'],
  [DIRECT, 'pages.metrics.cost.direct'],
  [COST, `${PREFIX}variable`],
  [PROFIT, `${PREFIX}profit`],
  [DIFFERENCE, PREFIX + DIFFERENCE],
]);

export const isExpenseMetric = (code: string) =>
  [PROFIT, RATE, VARIABLE].includes(code);
export const showsExpenseInput = (key: string) =>
  RECORDS.has(key) || LABELS.has(key);
export function expenseLabel(key: string) {
  if (key === 'expense' || key === 'after_sales')
    return `pages.datasources.sales.${key}`;
  return RECORDS.has(key) ? PREFIX + key : LABELS.get(key);
}

type Props = { result: PackMetricResult; token: string };
const FIRST_PAGE = 1;
const FORBIDDEN = 403;

function useExpenseCopy() {
  const intl = useIntl();
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  const amount = (value?: number | null) =>
    value == null
      ? t('pages.metrics.missingInput')
      : `${value.toLocaleString(intl.locale, { maximumFractionDigits: 6 })} ${t('common.unit.yuan')}`;
  return { t, amount };
}

// Use only the saved operands, even when the current month has since been corrected.
export function ExpenseEvidence({ result, token }: Props) {
  const { t, amount } = useExpenseCopy();
  const [selected, select] = useState<string>();
  const inputs = result.basis?.inputs;
  const profit = result.metricCode === PROFIT;
  const service = result.basis?.sourceVersionIds?.after_sales != null;
  const line = (key: string, value = inputs?.[key]) => {
    const label = t(expenseLabel(key) ?? key);
    const detail = RECORDS.has(key) && value != null;
    const deduction = profit && [DIRECT, COST, MANAGEMENT].includes(key);
    return (
      <Flex key={key} justify="space-between" gap="small" align="center" wrap>
        {detail ? (
          <Button
            type="link"
            size="small"
            aria-label={t(`${PREFIX}details`, { component: label })}
            onClick={() => select(key)}
          >
            {deduction && '− '}
            {label}
          </Button>
        ) : (
          <Typography.Text strong={key === PROFIT}>
            {deduction && '− '}
            {label}
          </Typography.Text>
        )}
        <Typography.Text strong={key === PROFIT}>
          {amount(value)}
        </Typography.Text>
      </Flex>
    );
  };
  return (
    <Flex vertical gap="small" style={{ width: '100%' }}>
      {profit && (
        <Typography.Text strong>{t(`${PREFIX}breakdown`)}</Typography.Text>
      )}
      {result.metricCode !== VARIABLE && line(REVENUE)}
      {profit && line(DIRECT)}
      {line(
        COST,
        result.metricCode === VARIABLE ? result.value : inputs?.[COST],
      )}
      {profit && line(MANAGEMENT)}
      {profit && line(PROFIT, result.value)}
      <Typography.Text strong>
        {t('pages.datasources.sales.expense')}
      </Typography.Text>
      {VARIABLE_ITEMS.map((key) => line(key))}
      <Typography.Text type="secondary">
        {t(PREFIX + (service ? 'compare' : 'notSelected'))}
      </Typography.Text>
      {service && line(SERVICE_FEE)}
      {service && line(DIFFERENCE)}
      {selected && (
        <LedgerDetails
          token={token}
          result={result}
          component={selected}
          close={() => select(undefined)}
        />
      )}
    </Flex>
  );
}

function LedgerDetails({
  token,
  result,
  component,
  close,
}: Props & { component: string; close: () => void }) {
  const { t, amount } = useExpenseCopy();
  const [page, setPage] = useState(FIRST_PAGE);
  const [data, setData] = useState<ExpenseRows>();
  const [error, setError] = useState<string>();
  useEffect(() => {
    let active = true;
    setData(undefined);
    setError(undefined);
    getExpenseRows(token, result, component, page)
      .then((response) => {
        if (active) setData(response);
      })
      .catch((failure) => {
        if (!active) return;
        if (failure instanceof MetricResultConflict)
          setError('pages.metrics.conflict');
        else
          setError(
            PREFIX +
              (failure?.response?.status === FORBIDDEN
                ? 'denied'
                : 'unavailable'),
          );
      });
    return () => {
      active = false;
    };
  }, [token, result, component, page]);
  const fields =
    component === SERVICE_FEE
      ? [{ title: t(`${PREFIX}ticket`), dataIndex: 'serviceNo' }]
      : [
          {
            title: t('pages.datasources.sales.field.expense_subject'),
            dataIndex: 'subject',
          },
          {
            title: t('pages.datasources.sales.field.expense_type'),
            dataIndex: 'type',
          },
        ];
  return (
    <Modal
      open
      title={t(PREFIX + component)}
      width={680}
      footer={null}
      onCancel={close}
    >
      {error ? (
        <Alert type="warning" title={t(error)} />
      ) : data?.page === page ? (
        <>
          <Typography.Paragraph>
            {t(`${PREFIX}source`, {
              file: data.source.fileName,
              sheet: data.source.sheetName,
              month: data.period,
              version: data.sourceVersionId,
            })}
          </Typography.Paragraph>
          <Table<ExpenseRow>
            rowKey="rowNo"
            size="small"
            dataSource={data.rows}
            scroll={{ x: 'max-content' }}
            pagination={{
              current: page,
              pageSize: data.size,
              total: data.total,
              showSizeChanger: false,
              onChange: setPage,
            }}
            columns={[
              { title: t('pages.metrics.cost.rowNo'), dataIndex: 'rowNo' },
              ...fields,
              {
                title: t('pages.datasources.sales.field.expense_amount'),
                dataIndex: 'amount',
                align: 'right',
                render: amount,
              },
            ]}
          />
        </>
      ) : (
        <Spin />
      )}
    </Modal>
  );
}
