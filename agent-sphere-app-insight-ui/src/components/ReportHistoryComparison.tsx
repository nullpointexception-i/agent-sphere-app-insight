import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Select,
  Space,
  Spin,
  Table,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import {
  compareReport,
  type ReportCompare,
  type ReportItem,
  type ReportMetricDelta,
} from '@/services/insight';
import { useShell } from '@/shell/context';
import {
  comparisonKind,
  numberedSection,
  reportLabel,
  reportVersion,
  snapshotDelta,
  snapshotValue,
} from './reportHistoryModel';

type Choice = { value: number; label: string };
type Pair = { left: number; right: number };

export function ReportHistoryComparison({
  reports,
}: {
  reports: ReportItem[];
}) {
  const intl = useIntl();
  const t = (id: string) => intl.formatMessage({ id });
  const [left, setLeft] = useState<Choice>();
  const [right, setRight] = useState<Choice>();
  const [pair, setPair] = useState<Pair>();
  const title = t('pages.reports.compareTitle');
  const options = reports
    .filter((row) => row.status !== 'GENERATING')
    .map((row) => ({ value: row.id, label: reportLabel(row, t) }));
  // A selection remains labelled when the reader filters for the other business month.
  function picker(
    name: string,
    selected: Choice | undefined,
    other: Choice | undefined,
    choose: (item?: Choice) => void,
  ) {
    return (
      <Space>
        {name}
        <Select<Choice>
          aria-label={name}
          allowClear
          labelInValue
          value={selected}
          showSearch={{ optionFilterProp: 'label' }}
          options={options.filter((item) => item.value !== other?.value)}
          style={{ width: 255 }}
          onChange={(choice) => {
            setPair(undefined);
            choose(choice);
          }}
        />
      </Space>
    );
  }
  return (
    <section aria-label={title}>
      <Card size="small" title={title}>
        <Space wrap style={{ marginBottom: 12 }}>
          {picker(t('pages.reports.compareBase'), left, right, setLeft)}
          {picker(t('pages.reports.compareTarget'), right, left, setRight)}
          <Button
            disabled={!left || !right || left.value === right.value}
            onClick={() =>
              left && right && setPair({ left: left.value, right: right.value })
            }
          >
            {t('pages.reports.compare')}
          </Button>
        </Space>
        {pair && <Comparison pair={pair} />}
      </Card>
    </section>
  );
}

function Comparison({ pair }: { pair: Pair }) {
  const intl = useIntl();
  const token = useShell().getToken();
  const t = (id: string) => intl.formatMessage({ id });
  const [data, setData] = useState<ReportCompare | null>();
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (!token) return;
    let active = true;
    setData(undefined);
    compareReport(token, pair.right, pair.left)
      .then((response) => {
        if (!active) return;
        if (
          response?.base?.id !== pair.left ||
          response.target?.id !== pair.right ||
          !Array.isArray(response.metrics)
        ) {
          throw new Error('Invalid report comparison');
        }
        setData(response);
      })
      .catch(() => {
        if (active) setData(null);
      });
    return () => {
      active = false;
    };
  }, [token, pair, retry]);
  if (data === undefined) return <Spin />;
  if (!data)
    return (
      <Alert
        showIcon
        type="error"
        title={t('pages.reports.compareFailed')}
        action={
          <Button onClick={() => setRetry((value) => value + 1)}>
            {t('pages.reports.history.retry')}
          </Button>
        }
      />
    );
  return <ComparisonTables data={data} />;
}

function ComparisonTables({ data }: { data: ReportCompare }) {
  const intl = useIntl();
  const t = (id: string) => intl.formatMessage({ id });
  const { base, target } = data;
  const sides = [base, target];
  const sections = [...new Set(sides.flatMap((item) => item.sections ?? []))];
  const headers = sides.map((item) => (
    <Space orientation="vertical" size={0} key={item.id}>
      {reportLabel(item, t)}
      <Typography.Text type="secondary">{reportVersion(item)}</Typography.Text>
    </Space>
  ));
  function cell(row: ReportMetricDelta, side: 'base' | 'target') {
    const metric = side === 'base' ? row.baseMetric : row.targetMetric;
    return (
      <Space orientation="vertical" size={0}>
        {snapshotValue(row[side], metric, t)}
        <Typography.Text type="secondary">
          {[metric?.resultId && `#${metric.resultId}`, metric?.metricVersion]
            .filter(Boolean)
            .join(' · ')}
        </Typography.Text>
      </Space>
    );
  }
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      <Typography.Text strong>
        {t(comparisonKind(base, target))}
      </Typography.Text>
      <Table<ReportMetricDelta>
        size="small"
        rowKey="code"
        pagination={false}
        dataSource={data.metrics}
        scroll={{ x: 720 }}
        columns={[
          { title: t('pages.reports.compareMetric'), dataIndex: 'code' },
          { title: headers[0], render: (_, row) => cell(row, 'base') },
          { title: headers[1], render: (_, row) => cell(row, 'target') },
          {
            title: t('pages.reports.compareDelta'),
            render: (_, row) => snapshotDelta(row, t),
          },
        ]}
      />
      <Table<string>
        size="small"
        rowKey={(code) => code}
        pagination={false}
        dataSource={sections}
        columns={[
          {
            title: t('pages.reports.templateSections'),
            render: (_, code) => code,
          },
          {
            title: `${t('pages.reports.compareBase')} #${base.id}`,
            render: (_, code) => numberedSection(base, code, t),
          },
          {
            title: `${t('pages.reports.compareTarget')} #${target.id}`,
            render: (_, code) => numberedSection(target, code, t),
          },
        ]}
      />
      <Typography.Text type="secondary">
        {`${t('pages.reports.compareFindings')}: ${data.baseFindingCount} → ${data.targetFindingCount}`}
      </Typography.Text>
    </Space>
  );
}
