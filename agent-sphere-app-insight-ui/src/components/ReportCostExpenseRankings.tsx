import { useIntl } from '@umijs/max';
import { Alert, Button, Modal, Space, Spin, Table, Typography } from 'antd';
import { useEffect, useLayoutEffect, useMemo, useState } from 'react';
import { RankingSummary } from '@/components/RankingEditor';
import {
  type CostDetails,
  type CostRow,
  readCostRankings,
} from '@/services/costRanking';
import {
  type ExpenseDetails,
  type ExpenseRow,
  readExpenseRankings,
} from '@/services/expenseRanking';
import {
  getCostRankingRows,
  getExpenseRankingRows,
  type ReportItem,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const money = new Intl.NumberFormat('en-US', { maximumFractionDigits: 6 });

type Selection =
  | { kind: 'cost'; ranking: number; group: number; page: number }
  | { kind: 'expense'; ranking: number; group: number; page: number };
type Details = CostDetails | ExpenseDetails | 'denied' | 'failed';

export function ReportCostExpenseRankings({ report }: { report: ReportItem }) {
  const intl = useIntl();
  const token = useShell().getToken();
  const t = (name: string) =>
    intl.formatMessage({ id: `pages.reports.rank.${name}` });
  const cost = useMemo(
    () => readCostRankings(report.jsonBody, report.period),
    [report.jsonBody, report.period],
  );
  const expense = useMemo(
    () => readExpenseRankings(report.jsonBody, report.period),
    [report.jsonBody, report.period],
  );
  const [selection, setSelection] = useState<Selection>();
  const [details, setDetails] = useState<Details>();
  useLayoutEffect(() => {
    setSelection(undefined);
    setDetails(undefined);
  }, [report.id, cost, expense, token]);
  useEffect(() => {
    if (!token || !selection) return;
    let active = true;
    setDetails(undefined);
    const load =
      selection.kind === 'cost'
        ? getCostRankingRows(
            token,
            report.id,
            selection.ranking + 1,
            selection.group + 1,
            selection.page,
          )
        : getExpenseRankingRows(
            token,
            report.id,
            selection.ranking + 1,
            selection.group + 1,
            selection.page,
          );
    load
      .then((data) => {
        if (!active) return;
        const frozen = selection.kind === 'cost' ? cost : expense;
        const ranking = frozen?.rankings[selection.ranking];
        const group = ranking?.groups[selection.group];
        const source =
          'costVersionId' in data ? data.costVersionId : data.expenseVersionId;
        if (
          !group ||
          !ranking ||
          data.reportId !== report.id ||
          data.period !== report.period ||
          data.datasetVersionId !== frozen?.release ||
          source !== frozen?.source ||
          data.rule?.metricCode !== ranking.rule.metricCode ||
          data.rule?.dimension !== ranking.rule.dimension ||
          data.rule?.limit !== ranking.rule.limit ||
          data.key !== group.key ||
          data.total !== group.rowCount ||
          !data.source ||
          data.page !== selection.page ||
          !Array.isArray(data.rows) ||
          (selection.kind === 'cost' &&
            data.rows.some(
              (row) => !('productCode' in row) || row.productCode !== group.key,
            ))
        ) {
          throw new Error('Unexpected cost or expense evidence');
        }
        setDetails(data);
      })
      .catch((error) => {
        if (active)
          setDetails(
            [401, 403].includes(error?.response?.status) ? 'denied' : 'failed',
          );
      });
    return () => {
      active = false;
    };
  }, [token, report.id, report.period, selection, cost, expense]);

  if (report.status === 'GENERATING') return null;
  if (cost === null || expense === null)
    return <Alert type="error" title={t('cost.invalid')} />;
  if (!cost && !expense) return null;
  const open = (next: Selection) => {
    setDetails(undefined);
    setSelection(next);
  };
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      <Typography.Text>{t('cost.online')}</Typography.Text>
      {cost?.rankings.map(({ rule, groups }, ranking) => (
        <section key={`cost:${rule.dimension}:${rule.metricCode}`}>
          <RankingSummary rule={rule} period={report.period} />
          <Typography.Paragraph type="secondary">
            {t('cost.formula')}
          </Typography.Paragraph>
          <Table
            size="small"
            rowKey="key"
            dataSource={groups}
            pagination={false}
            columns={[
              {
                title: t('cost.product_code'),
                dataIndex: 'key',
                render: (key: string, _: unknown, group: number) => (
                  <Button
                    type="link"
                    size="small"
                    onClick={() =>
                      open({ kind: 'cost', ranking, group, page: 1 })
                    }
                  >
                    {key}
                  </Button>
                ),
              },
              {
                title: t('cost.DIRECT_COST'),
                dataIndex: 'value',
                align: 'right',
                render: (value: number | null) =>
                  value == null ? t('cost.zero') : money.format(value),
              },
              {
                title: t('cost.material'),
                dataIndex: 'materialCost',
                align: 'right',
                render: money.format,
              },
              {
                title: t('cost.labor'),
                dataIndex: 'laborCost',
                align: 'right',
                render: money.format,
              },
              {
                title: t('cost.overhead'),
                dataIndex: 'manufacturingOverhead',
                align: 'right',
                render: money.format,
              },
            ]}
          />
        </section>
      ))}
      {expense?.rankings.map(({ rule, groups }, ranking) => (
        <section key={`expense:${rule.dimension}:${rule.metricCode}`}>
          <RankingSummary rule={rule} period={report.period} />
          <Typography.Paragraph type="secondary">
            {t('expense.formula')}
          </Typography.Paragraph>
          <Table
            size="small"
            rowKey="key"
            dataSource={groups}
            pagination={false}
            columns={[
              {
                title: t('expense.expense_category'),
                dataIndex: 'key',
                render: (key: string, _: unknown, group: number) => (
                  <Button
                    type="link"
                    size="small"
                    onClick={() =>
                      open({ kind: 'expense', ranking, group, page: 1 })
                    }
                  >
                    {intl.formatMessage({ id: `pages.metrics.expense.${key}` })}
                  </Button>
                ),
              },
              {
                title: t('expense.VARIABLE_COST'),
                dataIndex: 'value',
                align: 'right',
                render: (value: number | null) =>
                  value == null ? t('cost.zero') : money.format(value),
              },
            ]}
          />
        </section>
      ))}
      {selection && (
        <Modal
          open
          title={t(`${selection.kind}.rows`)}
          footer={null}
          onCancel={() => setSelection(undefined)}
          width={780}
        >
          {!details ? (
            <Spin />
          ) : typeof details === 'string' ? (
            <Alert type="error" title={t(`${selection.kind}.${details}`)} />
          ) : (
            <>
              <Typography.Paragraph>
                {intl.formatMessage(
                  { id: 'pages.reports.rank.cost.source' },
                  {
                    period: details.period,
                    release: String(details.datasetVersionId),
                    file: details.source.fileName,
                    sheet: details.source.sheetName,
                    version: String(
                      'costVersionId' in details
                        ? details.costVersionId
                        : details.expenseVersionId,
                    ),
                  },
                )}
              </Typography.Paragraph>
              {selection.kind === 'cost' ? (
                <Table<CostRow>
                  size="small"
                  rowKey="rowNo"
                  dataSource={details.rows as CostRow[]}
                  pagination={{
                    current: details.page,
                    pageSize: details.size,
                    total: details.total,
                    showSizeChanger: false,
                    onChange: (page) => setSelection({ ...selection, page }),
                  }}
                  columns={[
                    { title: t('cost.row'), dataIndex: 'rowNo' },
                    { title: t('cost.product_code'), dataIndex: 'productCode' },
                    {
                      title: t('cost.material'),
                      dataIndex: 'materialCost',
                      align: 'right',
                      render: money.format,
                    },
                    {
                      title: t('cost.labor'),
                      dataIndex: 'laborCost',
                      align: 'right',
                      render: money.format,
                    },
                    {
                      title: t('cost.overhead'),
                      dataIndex: 'manufacturingOverhead',
                      align: 'right',
                      render: money.format,
                    },
                  ]}
                />
              ) : (
                <Table<ExpenseRow>
                  size="small"
                  rowKey="rowNo"
                  dataSource={details.rows as ExpenseRow[]}
                  pagination={{
                    current: details.page,
                    pageSize: details.size,
                    total: details.total,
                    showSizeChanger: false,
                    onChange: (page) => setSelection({ ...selection, page }),
                  }}
                  columns={[
                    { title: t('expense.row'), dataIndex: 'rowNo' },
                    { title: t('expense.subject'), dataIndex: 'subject' },
                    { title: t('expense.type'), dataIndex: 'type' },
                    {
                      title: t('expense.amount'),
                      dataIndex: 'amount',
                      align: 'right',
                      render: money.format,
                    },
                  ]}
                />
              )}
            </>
          )}
        </Modal>
      )}
    </Space>
  );
}
