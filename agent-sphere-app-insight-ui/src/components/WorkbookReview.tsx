import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Flex,
  InputNumber,
  Select,
  Spin,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useRef, useState } from 'react';
import {
  BUSINESS_TABLES,
  type BusinessDateReview,
  type BusinessTable,
  previewWorkbook,
  type SalesMapping,
  type SalesSummary,
  type WorkbookPreview,
} from '@/services/insight';

const FIELDS = [
  'order_no',
  'business_date',
  'user_id',
  'product_code',
  'sales_channel',
  'gross_gmv',
  'refund_amount',
  'payment_status',
];
const COST_MONEY = ['material_cost', 'labor_cost', 'manufacturing_overhead'];
const COST_FIELDS = ['product_code', 'business_date', ...COST_MONEY];
const INVENTORY_MONEY = ['opening_inventory', 'closing_inventory'];
const PICKING_COUNTS = ['picking_lines', 'picking_error_lines'];
const TABLE_FIELDS: Record<BusinessTable, string[]> = {
  sales: FIELDS,
  cost: COST_FIELDS,
  inventory: ['business_date', ...INVENTORY_MONEY],
  picking: ['business_date', ...PICKING_COUNTS],
  expense: [
    'expense_subject',
    'expense_type',
    'expense_amount',
    'business_date',
  ],
  after_sales: ['service_no', 'after_sales_fee', 'business_date'],
  budget: ['budget_metric', 'budget_target', 'business_date'],
};
const MONEY = [
  'gross_gmv',
  'refund_amount',
  ...COST_MONEY,
  ...INVENTORY_MONEY,
  'expense_amount',
  'after_sales_fee',
  'budget_target',
];
const UNITS = ['CNY', 'FEN', 'WAN_CNY'];
const PREFIX = 'pages.datasources.sales.';
type Choice =
  | SalesMapping
  | (Pick<SalesMapping, 'sheet' | 'tableType'> & { headerRow?: number });
type Kind = BusinessTable | 'generic';

function hasSummary(kind: BusinessTable, review: WorkbookPreview) {
  if (kind === 'inventory' || kind === 'picking') {
    const fields = kind === 'inventory' ? INVENTORY_MONEY : PICKING_COUNTS;
    const months = review.fulfillmentSummaries;
    return (
      Array.isArray(months) &&
      months.length > 0 &&
      months.every(
        (month) =>
          month.period &&
          month.rowCount > 0 &&
          month.rowCount === month.sourceRows?.length &&
          fields.every((key) => Number.isFinite(month.totals?.[key])),
      )
    );
  }
  if (kind === 'cost') return Boolean(review.costSummary);
  if (kind === 'expense' || kind === 'after_sales' || kind === 'budget') {
    const months = review.financeSummaries;
    return (
      Array.isArray(months) &&
      months.length > 0 &&
      months.every(
        (month) =>
          month.period &&
          month.rowCount > 0 &&
          month.sourceRows?.length === month.rowCount &&
          Number.isFinite(month.amount),
      )
    );
  }
  return Boolean(review.sales.summary || review.sales.monthlySummaries?.length);
}

function issueLabel(kind: BusinessTable, code: string) {
  if (
    (kind === 'expense' || kind === 'after_sales' || kind === 'budget') &&
    code === 'EMPTY'
  )
    return 'financeEmpty';
  if (kind === 'cost' && code === 'EMPTY') return 'costEmpty';
  if (kind === 'cost' && code === 'MULTIPLE_MONTHS') return 'costMonths';
  if (kind === 'picking' && code === 'INVALID') return 'pickingInvalid';
  if ((kind === 'picking' || kind === 'inventory') && code === 'EMPTY')
    return 'fulfillmentEmpty';
  return `issue.${code}`;
}

function useSalesCopy() {
  const intl = useIntl();
  return (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: PREFIX + key }, values);
}

function sourceRanges(rows: number[]) {
  const ranges: string[] = [];
  for (let i = 0; i < rows.length; i++) {
    const start = rows[i];
    while (rows[i + 1] === rows[i] + 1) i++;
    ranges.push(start === rows[i] ? String(start) : `${start}–${rows[i]}`);
  }
  return ranges.join(', ');
}

type ReviewProps = {
  file: File;
  token: string;
  period?: string;
  onDecision: (mapping: SalesMapping | null | undefined) => void;
};

// Undefined is still being reviewed. Null is an explicit generic workbook.
export function WorkbookReview({
  file,
  token,
  period,
  onDecision,
}: ReviewProps) {
  const t = useSalesCopy();
  const [review, setReview] = useState<WorkbookPreview>();
  const [kind, setKind] = useState<Kind>();
  const [loading, setLoading] = useState(false);
  const [failed, setFailed] = useState(false);
  const current = useRef(0);

  const choose = (next: Kind, result: WorkbookPreview) => {
    setKind(next);
    const sales = result.sales;
    if (next === 'generic') {
      onDecision(
        sales.businessDate && !sales.businessDate.issues.length
          ? null
          : undefined,
      );
      return;
    }
    const ready = hasSummary(next, result);
    onDecision(ready && !sales.issues.length ? sales.mapping : undefined);
  };

  const inspect = async (choice?: Choice) => {
    const request = ++current.current;
    setLoading(true);
    setFailed(false);
    onDecision(undefined);
    try {
      const next = await previewWorkbook(token, file, choice, { period });
      if (request !== current.current) return;
      if (
        !next?.sales?.mapping?.layout ||
        !BUSINESS_TABLES.includes(next.sales.mapping.tableType ?? 'sales') ||
        (choice?.tableType &&
          choice.tableType !== (next.sales.mapping.tableType ?? 'sales')) ||
        !Array.isArray(next.sales.issues) ||
        !Array.isArray(next.sales.sheetNames)
      ) {
        setFailed(true);
        return;
      }
      setReview(next);
      choose(
        choice || next.sales.suggested
          ? (next.sales.mapping.tableType ?? 'sales')
          : 'generic',
        next,
      );
    } catch {
      if (request === current.current) setFailed(true);
    } finally {
      if (request === current.current) setLoading(false);
    }
  };

  useEffect(() => {
    if (token) void inspect();
    return () => {
      current.current++;
    };
  }, [file, token, period]);

  return (
    <Card size="small" style={{ marginTop: 12 }} title={file.name}>
      {failed || !token ? (
        <Alert
          type="error"
          showIcon
          title={t('previewFailed')}
          action={
            <Button disabled={!token} onClick={() => void inspect()}>
              {t('retry')}
            </Button>
          }
        />
      ) : null}
      {loading ? <Spin size="small" /> : null}
      {review && !failed && !loading ? (
        <Flex vertical gap="small">
          <Flex gap="small" align="center">
            <Typography.Text>{t('type')}</Typography.Text>
            <Select
              aria-label={t('type')}
              value={kind}
              style={{ minWidth: 185 }}
              options={[...BUSINESS_TABLES, 'generic'].map((value) => ({
                value,
                label: t(value),
              }))}
              onChange={(next: Kind) => {
                if (next === 'generic') return choose(next, review);
                const { sheet, headerRow } = review.sales.mapping;
                void inspect({ sheet, headerRow, tableType: next });
              }}
            />
          </Flex>
          {kind && kind !== 'generic' ? (
            <SalesFields
              review={review}
              onChange={(choice) => inspect({ ...choice, tableType: kind })}
              onEditing={() => onDecision(undefined)}
            />
          ) : (
            <>
              <Typography.Text type="secondary">
                {t('genericHint')}
              </Typography.Text>
              <SalesReconciliation
                sheet={review.sales.mapping.sheet}
                businessDate={review.sales.businessDate}
              />
            </>
          )}
        </Flex>
      ) : null}
    </Card>
  );
}

export function SalesFields({
  review,
  onChange,
  onEditing,
}: {
  review: WorkbookPreview;
  onChange: (choice: Choice) => void;
  onEditing: () => void;
}) {
  const t = useSalesCopy();
  const {
    mapping,
    sheetNames,
    issues,
    summary,
    monthlySummaries,
    reused,
    businessDate,
  } = review.sales;
  const kind = mapping.tableType ?? 'sales';
  const cost = kind === 'cost';
  const finance =
    kind === 'expense' || kind === 'after_sales' || kind === 'budget';
  const fieldLabel = (field: string) =>
    t(cost && field === 'product_code' ? 'costProduct' : `field.${field}`);
  const sheet = review.sheets.find((item) => item.name === mapping.sheet);
  const options = sheet?.headers.map((label, i) => ({
    label: `${i + 1} · ${label}`,
    value: i + 1,
    disabled: !label.trim(),
  }));
  const [header, setHeader] = useState<number | null>(mapping.headerRow);
  const [changed, setChanged] = useState(false);
  const selectColumn = (field: string, column?: number) => {
    const columns = { ...mapping.columns };
    if (column) columns[field] = column;
    else delete columns[field];
    const units = { ...mapping.units };
    if (MONEY.includes(field)) delete units[field];
    onChange({ ...mapping, columns, units });
  };
  return (
    <Flex vertical gap="small">
      <Flex gap="small" align="center" wrap>
        <Typography.Text>{t('sheet')}</Typography.Text>
        <Select
          aria-label={t('sheet')}
          value={mapping.sheet}
          options={sheetNames.map((value) => ({ value, label: value }))}
          onChange={(sheet) => onChange({ sheet })}
          style={{ minWidth: 160 }}
        />
        <Typography.Text>{t('header')}</Typography.Text>
        <InputNumber
          aria-label={t('header')}
          value={header}
          min={1}
          precision={0}
          onChange={(value) => {
            setHeader(value);
            setChanged(true);
            onEditing();
          }}
          onBlur={() => {
            if (changed && header)
              onChange({ sheet: mapping.sheet, headerRow: header });
          }}
          onPressEnter={(event) => event.currentTarget.blur()}
        />
        {reused ? <Tag color="blue">{t('reused')}</Tag> : null}
      </Flex>
      <Typography.Text type="secondary">
        {t(kind === 'sales' ? 'hint' : `${kind}Hint`)}
      </Typography.Text>
      <Table
        size="small"
        rowKey={(field) => field}
        dataSource={TABLE_FIELDS[kind]}
        pagination={false}
        columns={[
          { title: t('field'), render: (_, field) => fieldLabel(field) },
          {
            title: t('column'),
            render: (_, field) => (
              <Select
                aria-label={fieldLabel(field)}
                allowClear
                style={{ width: '100%', minWidth: 145 }}
                disabled={changed}
                options={options}
                value={mapping.columns[field]}
                placeholder={t('unmapped')}
                onChange={(value) => selectColumn(field, value)}
              />
            ),
          },
          {
            title: t('unit'),
            render: (_, field) =>
              MONEY.includes(field) ? (
                <Select
                  aria-label={t('fieldUnit', { field: fieldLabel(field) })}
                  style={{ minWidth: 95 }}
                  disabled={changed || !mapping.columns[field]}
                  placeholder={t('unit')}
                  value={mapping.units[field]}
                  options={UNITS.map((value) => ({
                    value,
                    label: t(`unit.${value}`),
                  }))}
                  onChange={(unit) =>
                    onChange({
                      ...mapping,
                      units: { ...mapping.units, [field]: unit },
                    })
                  }
                />
              ) : null,
          },
          {
            title: t('example'),
            ellipsis: true,
            render: (_, field) =>
              sheet?.columns[mapping.columns[field] - 1]?.sampleValues[0],
          },
        ]}
      />
      {issues.length > 0 ? (
        <Alert
          type="warning"
          showIcon
          title={t('problems', { count: issues.length })}
          description={
            <div style={{ maxHeight: 120, overflowY: 'auto' }}>
              {issues.map(({ code, field, row }) => (
                <div key={`${code}-${field}-${row}`}>
                  {row ? t('row', { row }) : null}
                  {field
                    ? t('problemField', { field: fieldLabel(field) })
                    : null}
                  {t(issueLabel(kind, code))}
                </div>
              ))}
            </div>
          }
        />
      ) : null}
      {!changed &&
        !issues.length &&
        (kind === 'inventory' || kind === 'picking') &&
        hasSummary(kind, review) &&
        review.fulfillmentSummaries?.map(({ period, totals }) => (
          <div key={period}>{t(`${kind}Summary`, { period, ...totals })}</div>
        ))}
      {finance &&
        !changed &&
        !issues.length &&
        hasSummary(kind, review) &&
        review.financeSummaries?.map(({ period, rowCount, amount }) => (
          <div key={period}>
            {t('financeSummary', { period, rows: rowCount, amount })}
          </div>
        ))}
      {cost && review.costSummary && !changed ? (
        <div>
          {t('costSummary', {
            period: review.costSummary.period,
            rows: review.costSummary.rowCount,
            material: review.costSummary.materialCost,
            labor: review.costSummary.laborCost,
            overhead: review.costSummary.manufacturingOverhead,
          })}
          <div>
            {t('sourceRows', {
              rows: sourceRanges(review.costSummary.sourceRows),
            })}
          </div>
        </div>
      ) : null}
      {businessDate &&
      (summary || businessDate.periods.length > 0) &&
      !changed ? (
        <SalesReconciliation
          sheet={mapping.sheet}
          summary={summary}
          summaries={monthlySummaries}
          businessDate={businessDate}
        />
      ) : null}
    </Flex>
  );
}

export function SalesReconciliation({
  sheet,
  summary,
  summaries,
  businessDate,
}: {
  sheet: string;
  summary?: SalesSummary | null;
  summaries?: SalesSummary[];
  businessDate?: BusinessDateReview | null;
}) {
  const intl = useIntl();
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);
  const monthly = summaries?.length ? summaries : summary ? [summary] : [];
  return (
    <div>
      {monthly.map((item) => (
        <div key={item.period}>
          {intl.formatMessage(
            { id: 'pages.datasources.sales.summary' },
            {
              sheet,
              period: item.period,
              rows: item.rowCount,
              gross: item.grossGmv,
              refund: item.refundAmount,
            },
          )}
          <div>
            {intl.formatMessage(
              { id: 'pages.datasources.sales.sourceRows' },
              { rows: sourceRanges(item.sourceRows) },
            )}
          </div>
        </div>
      ))}
      {businessDate ? (
        <div>
          {t('pages.datasources.sales.dateSource', {
            source: t(
              `pages.datasources.sales.dateSource.${businessDate.source}`,
            ),
          })}
        </div>
      ) : null}
      {businessDate?.periods
        .filter((item) => item.rowCount > 0)
        .map((item) => (
          <div key={item.period}>
            {t('pages.datasources.sales.periodEvidence', {
              period: item.period,
              rows: item.rowCount,
              sourceRows: sourceRanges(item.sourceRows),
            })}
          </div>
        ))}
    </div>
  );
}
