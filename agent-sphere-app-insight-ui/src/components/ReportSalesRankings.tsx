import { useIntl } from '@umijs/max';
import { Alert, Button, Modal, Space, Spin, Table, Typography } from 'antd';
import { RankingSummary } from '@/components/RankingEditor';
import { useRankingOrders } from '@/hooks/useRankingOrders';
import type { ReportItem } from '@/services/insight';
import type { SalesGroup } from '@/services/salesRanking';

const percent = new Intl.NumberFormat('en-US', {
  style: 'percent',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});
const money = new Intl.NumberFormat('en-US', { maximumFractionDigits: 6 });
const pageSize = 10;

export function ReportSalesRankings({ report }: { report: ReportItem }) {
  const intl = useIntl();
  const t = (name: string, values?: Record<string, string>) =>
    intl.formatMessage({ id: `pages.reports.rank.${name}` }, values);
  const { frozen, group, details, open } = useRankingOrders(report);
  if (report.status === 'GENERATING' || frozen === undefined) return null;
  if (!frozen) return <Alert type="error" title={t('invalid')} />;
  const source = t('source', {
    period: report.period,
    release: String(frozen.release),
    sales: String(frozen.sales),
  });
  const amounts = [
    {
      title: t('gross'),
      dataIndex: 'grossGmv',
      align: 'right' as const,
      render: money.format,
    },
    {
      title: t('refund'),
      dataIndex: 'refundAmount',
      align: 'right' as const,
      render: money.format,
    },
  ];
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      <Typography.Text>{t('online')}</Typography.Text>
      <Typography.Text type="secondary">{source}</Typography.Text>
      {frozen.rankings.map(({ rule, groups }, ranking) => (
        <section key={`${rule.dimension}:${rule.metricCode}`}>
          <RankingSummary rule={rule} period={report.period} />
          <Typography.Paragraph type="secondary">
            {t(`formula.${rule.metricCode}`)}
          </Typography.Paragraph>
          <Table<SalesGroup>
            size="small"
            rowKey="key"
            dataSource={groups}
            pagination={false}
            scroll={{ x: 'max-content' }}
            columns={[
              {
                title: t(rule.dimension),
                dataIndex: 'key',
                render: (key: string, _, index) => (
                  <Button
                    type="link"
                    size="small"
                    onClick={() => open({ ranking, group: index })}
                  >
                    {key}
                  </Button>
                ),
              },
              {
                title: t(rule.metricCode),
                dataIndex: 'value',
                align: 'right',
                render: (value: number | null) =>
                  value == null
                    ? t('zero')
                    : rule.metricCode === 'REFUND_RATE'
                      ? percent.format(value)
                      : t('revenue', { value: money.format(value) }),
              },
              ...amounts,
            ]}
          />
        </section>
      ))}
      {group && (
        <Modal
          open
          title={t('orders', { key: group.key })}
          footer={null}
          onCancel={() => open()}
          width={680}
        >
          <Typography.Paragraph>{source}</Typography.Paragraph>
          {!details ? (
            <Spin />
          ) : typeof details === 'string' ? (
            <Alert type="error" title={t(details)} />
          ) : (
            <Table
              size="small"
              dataSource={details}
              rowKey="rowNo"
              scroll={{ x: 'max-content' }}
              pagination={{
                pageSize,
                hideOnSinglePage: true,
                showSizeChanger: false,
              }}
              columns={[
                { title: t('row'), dataIndex: 'rowNo' },
                { title: t('order'), dataIndex: 'orderNo' },
                ...amounts,
              ]}
            />
          )}
        </Modal>
      )}
    </Space>
  );
}
