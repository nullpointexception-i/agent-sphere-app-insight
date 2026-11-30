import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Descriptions,
  Input,
  Select,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  type AuditItem,
  type DataContractItem,
  getAudit,
  getDataContracts,
  getModelSummary,
  getObjectTrace,
  getObjectTypes,
  getPackManifest,
  type InsightObjectType,
  type ModelSummary,
  type ObjectTrace,
  type PackManifestView,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function ModelPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [summary, setSummary] = useState<ModelSummary | null>(null);
  const [manifest, setManifest] = useState<PackManifestView | null>(null);
  const [contracts, setContracts] = useState<DataContractItem[]>([]);
  const [objectTypes, setObjectTypes] = useState<InsightObjectType[]>([]);
  const [objectType, setObjectType] = useState('');
  const [objectKey, setObjectKey] = useState('');
  const [objectTrace, setObjectTrace] = useState<ObjectTrace | null>(null);
  const [objectFailed, setObjectFailed] = useState(false);
  const [events, setEvents] = useState<AuditItem[]>([]);
  const [relationKeyword, setRelationKeyword] = useState('');
  const [failed, setFailed] = useState(false);
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem('insight.datasetVersionId');
  const datasetVersionId = raw ? Number(raw) : 0;

  useEffect(() => {
    if (!token) return;
    let active = true;
    getModelSummary(
      token,
      Number.isFinite(datasetVersionId) && datasetVersionId > 0
        ? datasetVersionId
        : undefined,
    )
      .then((data) => {
        if (active) {
          setSummary(data);
          setFailed(false);
        }
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [token, datasetVersionId]);

  useEffect(() => {
    if (!token) return;
    let active = true;
    getPackManifest(token, packCode)
      .then((data) => {
        if (active) setManifest(data);
      })
      .catch(() => {
        if (active) setManifest(null);
      });
    getDataContracts(token, packCode)
      .then((data) => {
        if (active) setContracts(data);
      })
      .catch(() => {
        if (active) setContracts([]);
      });
    return () => {
      active = false;
    };
  }, [token, packCode]);

  useEffect(() => {
    if (!token) return;
    let active = true;
    getObjectTypes(token, packCode)
      .then((items) => {
        if (active) {
          setObjectTypes(items);
          setObjectType(items[0]?.typeCode ?? '');
        }
      })
      .catch(() => {
        if (active) setObjectTypes([]);
      });
    return () => {
      active = false;
    };
  }, [token, packCode]);

  useEffect(() => {
    if (!token) return;
    let active = true;
    getAudit(token, 10)
      .then((data) => {
        if (active) setEvents(data);
      })
      .catch(() => {
        if (active) setEvents([]);
      });
    return () => {
      active = false;
    };
  }, [token]);

  const queryObject = async () => {
    if (!token || !objectType || !objectKey.trim()) return;
    setObjectFailed(false);
    try {
      setObjectTrace(
        await getObjectTrace(token, packCode, objectType, objectKey.trim()),
      );
    } catch {
      setObjectTrace(null);
      setObjectFailed(true);
    }
  };

  return (
    <PageShell
      title={t('menu.model')}
      description={t('pages.model.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.model.failed')}
        />
      ) : null}
      {manifest ? (
        <Card
          size="small"
          title={t('pages.model.packTitle')}
          style={{ marginBottom: 16 }}
        >
          <Descriptions size="small" column={3}>
            <Descriptions.Item label={t('pages.metrics.code')}>
              {manifest.code}
            </Descriptions.Item>
            <Descriptions.Item label={t('common.version')}>
              {manifest.version}
            </Descriptions.Item>
            <Descriptions.Item label={t('common.status')}>
              <Tag>{manifest.status}</Tag>
            </Descriptions.Item>
          </Descriptions>
          <Table
            size="small"
            rowKey="code"
            pagination={false}
            dataSource={manifest.metrics}
            columns={[
              { title: t('pages.metrics.code'), dataIndex: 'code', width: 100 },
              { title: t('pages.metrics.name'), dataIndex: 'name' },
              {
                title: t('pages.model.packKind'),
                dataIndex: 'kind',
                width: 120,
              },
              { title: t('pages.metrics.unit'), dataIndex: 'unit', width: 90 },
            ]}
          />
          <Table
            style={{ marginTop: 12 }}
            size="small"
            rowKey={(row) => `${row.objectType}-${row.sheetName}`}
            pagination={false}
            dataSource={manifest.datasets}
            columns={[
              {
                title: t('pages.model.entity'),
                dataIndex: 'objectType',
                width: 160,
              },
              { title: t('pages.model.sheet'), dataIndex: 'sheetName' },
              { title: t('pages.model.grain'), dataIndex: 'grain', width: 160 },
            ]}
          />
        </Card>
      ) : null}
      <Card
        size="small"
        title={t('pages.model.contracts')}
        style={{ marginTop: 16 }}
      >
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={contracts}
          locale={{ emptyText: t('common.empty') }}
          columns={[
            {
              title: t('pages.model.contractCode'),
              dataIndex: 'code',
              width: 180,
            },
            { title: t('pages.model.contractName'), dataIndex: 'name' },
            {
              title: t('pages.model.contractVersion'),
              dataIndex: 'version',
              width: 100,
            },
            {
              title: t('pages.model.contractStatus'),
              dataIndex: 'status',
              width: 110,
              render: (value: string) => <Tag>{value}</Tag>,
            },
          ]}
        />
      </Card>
      {!summary?.datasetVersionId ? (
        <Alert type="info" showIcon title={t('pages.model.noDataset')} />
      ) : (
        <Space orientation="vertical" size={16} style={{ width: '100%' }}>
          <Card size="small">
            <Descriptions size="small" column={2}>
              <Descriptions.Item label={t('pages.trusted.datasetVersion')}>
                {summary.datasetVersion ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.trusted.rowCount')}>
                {summary.fields.length}
              </Descriptions.Item>
            </Descriptions>
          </Card>

          <Card size="small" title={t('pages.model.coverage')}>
            <Descriptions size="small" column={4}>
              <Descriptions.Item label={t('pages.model.entities')}>
                {summary.entities.length}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.model.fieldsTitle')}>
                {summary.fields.length}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.model.metrics')}>
                {summary.metrics.length}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.model.relations')}>
                {summary.relations.length}
              </Descriptions.Item>
            </Descriptions>
          </Card>

          <Card size="small" title={t('pages.model.entities')}>
            <Table
              size="small"
              rowKey="name"
              pagination={false}
              dataSource={summary.entities}
              columns={[
                { title: t('pages.model.entity'), dataIndex: 'name' },
                {
                  title: t('pages.model.keyField'),
                  dataIndex: 'keyField',
                  width: 160,
                },
                {
                  title: t('pages.model.fields'),
                  dataIndex: 'fields',
                  render: (value: string[]) => (
                    <Space size={4} wrap>
                      {value.map((field) => (
                        <Tag key={field}>{field}</Tag>
                      ))}
                    </Space>
                  ),
                },
              ]}
            />
          </Card>

          <Card size="small" title={t('pages.model.fieldsTitle')}>
            <Table
              size="small"
              rowKey="physicalColumn"
              pagination={false}
              dataSource={summary.fields}
              columns={[
                {
                  title: t('pages.model.semanticField'),
                  dataIndex: 'semanticField',
                },
                {
                  title: t('pages.model.physicalColumn'),
                  dataIndex: 'physicalColumn',
                },
                {
                  title: t('pages.model.dataType'),
                  dataIndex: 'dataType',
                  width: 110,
                },
                {
                  title: t('pages.model.pii'),
                  dataIndex: 'pii',
                  width: 90,
                  render: (value: boolean) =>
                    value ? <Tag color="red">PII</Tag> : '-',
                },
              ]}
            />
          </Card>

          <Card size="small" title={t('pages.model.metrics')}>
            <Table
              size="small"
              rowKey="code"
              pagination={false}
              dataSource={summary.metrics}
              columns={[
                {
                  title: t('pages.metrics.code'),
                  dataIndex: 'code',
                  width: 90,
                },
                { title: t('pages.metrics.name'), dataIndex: 'name' },
                {
                  title: t('pages.metrics.unit'),
                  dataIndex: 'unit',
                  width: 90,
                },
                { title: t('pages.metrics.definition'), dataIndex: 'source' },
              ]}
            />
          </Card>

          <Card size="small" title={t('pages.model.relations')}>
            <Input
              value={relationKeyword}
              onChange={(event) => setRelationKeyword(event.target.value)}
              placeholder={t('pages.model.relationSearch')}
              style={{ width: 280, marginBottom: 12 }}
              allowClear
            />
            <Table
              size="small"
              rowKey={(row) => `${row.from}-${row.to}-${row.key}`}
              pagination={false}
              dataSource={summary.relations.filter((row) =>
                relationKeyword
                  ? `${row.from} ${row.to} ${row.key} ${row.description ?? ''}`
                      .toLowerCase()
                      .includes(relationKeyword.toLowerCase())
                  : true,
              )}
              columns={[
                { title: t('pages.model.from'), dataIndex: 'from', width: 140 },
                { title: t('pages.model.to'), dataIndex: 'to', width: 140 },
                { title: t('pages.model.key'), dataIndex: 'key', width: 140 },
                {
                  title: t('pages.model.relation'),
                  dataIndex: 'description',
                  render: (value: string) => (
                    <Typography.Text type="secondary">{value}</Typography.Text>
                  ),
                },
              ]}
            />
          </Card>
        </Space>
      )}
      <Card
        size="small"
        title={t('pages.model.events')}
        style={{ marginTop: 16 }}
      >
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={events}
          locale={{ emptyText: t('pages.model.eventsEmpty') }}
          columns={[
            { title: t('pages.model.eventAction'), dataIndex: 'action' },
            {
              title: t('pages.model.eventObject'),
              dataIndex: 'objectType',
              width: 140,
            },
            {
              title: t('pages.model.eventObjectId'),
              dataIndex: 'objectId',
              width: 140,
              render: (value: string | null) => value ?? '-',
            },
            {
              title: t('pages.model.eventUser'),
              dataIndex: 'username',
              width: 140,
              render: (value: string | null) => value ?? '-',
            },
            {
              title: t('pages.model.eventAt'),
              dataIndex: 'createdAt',
              width: 180,
            },
          ]}
        />
      </Card>
      <Card
        size="small"
        title={t('pages.model.objectQuery')}
        style={{ marginTop: 16 }}
      >
        <Space wrap style={{ marginBottom: 12 }}>
          <Select
            value={objectType || undefined}
            onChange={setObjectType}
            options={objectTypes.map((item) => ({
              value: item.typeCode,
              label: `${item.name} (${item.typeCode})`,
            }))}
            style={{ width: 220 }}
          />
          <Input
            value={objectKey}
            onChange={(event) => setObjectKey(event.target.value)}
            placeholder={t('pages.model.objectKey')}
            style={{ width: 220 }}
          />
          <Button type="primary" onClick={() => void queryObject()}>
            {t('pages.model.query')}
          </Button>
        </Space>
        {objectFailed ? (
          <Alert type="warning" showIcon title={t('pages.model.failed')} />
        ) : null}
        {objectTrace ? (
          <Typography.Paragraph
            style={{ whiteSpace: 'pre-wrap', marginBottom: 0 }}
          >
            {JSON.stringify(objectTrace, null, 2)}
          </Typography.Paragraph>
        ) : null}
      </Card>
    </PageShell>
  );
}
