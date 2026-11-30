import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Input,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  type DatasetVersionItem,
  type FindingItem,
  getDatasetVersions,
  getFindings,
  searchTrace,
  type TraceRow,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function TracePage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [keyword, setKeyword] = useState('');
  const [rows, setRows] = useState<TraceRow[]>([]);
  const [versions, setVersions] = useState<DatasetVersionItem[]>([]);
  const [findingTimeline, setFindingTimeline] = useState<FindingItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem('insight.datasetVersionId');
  const datasetVersionId = raw ? Number(raw) : 0;

  const load = (value = keyword) => {
    if (!token || !datasetVersionId) return;
    searchTrace(token, datasetVersionId, value || undefined)
      .then((data) => {
        setRows(data);
        setFailed(false);
      })
      .catch(() => setFailed(true));
    getFindings(token, datasetVersionId)
      .then((items) => {
        const key = value.trim().toLowerCase();
        setFindingTimeline(
          items
            .filter((item) =>
              key ? item.objectKey.toLowerCase().includes(key) : true,
            )
            .slice(0, 20),
        );
      })
      .catch(() => setFindingTimeline([]));
  };

  useEffect(() => {
    const pending = localStorage.getItem('insight.traceKeyword');
    if (pending) {
      localStorage.removeItem('insight.traceKeyword');
      setKeyword(pending);
      load(pending);
      return;
    }
    load('');
  }, [token, datasetVersionId]);

  useEffect(() => {
    if (!token) return;
    getDatasetVersions(token)
      .then((data) => setVersions(data.slice(0, 10)))
      .catch(() => setVersions([]));
  }, [token]);

  const renderData = (value: string) => {
    try {
      const parsed = JSON.parse(value) as Record<string, unknown>;
      return (
        <Space size={4} wrap>
          {Object.entries(parsed)
            .slice(0, 8)
            .map(([key, item]) => (
              <Tag key={key}>{`${key}: ${String(item ?? '')}`}</Tag>
            ))}
        </Space>
      );
    } catch {
      return <Typography.Text code>{value}</Typography.Text>;
    }
  };

  return (
    <PageShell
      title={t('menu.trace')}
      description={t('pages.trace.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.trace.failed')}
        />
      ) : null}
      {!datasetVersionId ? (
        <Alert type="info" showIcon title={t('common.noDataset')} />
      ) : (
        <>
          <Space style={{ marginBottom: 12 }}>
            <Input
              value={keyword}
              onChange={(event) => setKeyword(event.target.value)}
              placeholder={t('pages.trace.keyword')}
              style={{ width: 320 }}
              onPressEnter={() => load()}
            />
            <Button type="primary" onClick={() => load()}>
              {t('pages.trace.search')}
            </Button>
          </Space>
          {versions.length ? (
            <Card
              size="small"
              title={t('pages.trace.versionTimeline')}
              style={{ marginBottom: 12 }}
            >
              <Table
                size="small"
                rowKey="id"
                pagination={false}
                dataSource={versions}
                columns={[
                  {
                    title: t('pages.datasources.version'),
                    dataIndex: 'version',
                  },
                  {
                    title: t('pages.trace.asOf'),
                    dataIndex: 'asOf',
                    width: 130,
                    render: (value: string | null) => value ?? '-',
                  },
                  {
                    title: t('pages.datasources.rowCount'),
                    dataIndex: 'rowCount',
                    width: 100,
                    render: (value: number | null) => value ?? '-',
                  },
                  {
                    title: t('common.status'),
                    dataIndex: 'status',
                    width: 120,
                    render: (value: string) => (
                      <Tag color={value === 'PUBLISHED' ? 'green' : 'gold'}>
                        {value}
                      </Tag>
                    ),
                  },
                  {
                    title: t('common.createdAt'),
                    dataIndex: 'createdAt',
                    width: 180,
                  },
                ]}
              />
            </Card>
          ) : null}
          <Card size="small">
            <Table
              size="small"
              rowKey="rowNo"
              pagination={false}
              dataSource={rows}
              locale={{ emptyText: t('pages.trace.empty') }}
              columns={[
                {
                  title: t('pages.trace.rowNo'),
                  dataIndex: 'rowNo',
                  width: 90,
                },
                {
                  title: t('pages.trace.data'),
                  dataIndex: 'data',
                  render: renderData,
                },
              ]}
            />
          </Card>
          <Card
            size="small"
            title={t('pages.trace.findingTimeline')}
            style={{ marginTop: 12 }}
          >
            <Table
              size="small"
              rowKey={(row) =>
                String(row.id ?? `${row.ruleId}-${row.objectKey}`)
              }
              pagination={false}
              dataSource={findingTimeline}
              locale={{ emptyText: t('pages.trace.findingEmpty') }}
              columns={[
                {
                  title: t('pages.findings.createdAt'),
                  dataIndex: 'createdAt',
                  width: 180,
                  render: (value: string | null) => value ?? '-',
                },
                {
                  title: t('pages.overview.table.rule'),
                  dataIndex: 'ruleId',
                  width: 110,
                },
                {
                  title: t('pages.findings.object'),
                  dataIndex: 'objectKey',
                },
                {
                  title: t('common.status'),
                  dataIndex: 'status',
                  width: 140,
                  render: (value: string) => <Tag>{value}</Tag>,
                },
              ]}
            />
          </Card>
        </>
      )}
    </PageShell>
  );
}
