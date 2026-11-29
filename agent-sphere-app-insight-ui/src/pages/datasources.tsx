import { InboxOutlined } from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Checkbox,
  Divider,
  Input,
  Progress,
  Select,
  Space,
  Spin,
  Table,
  Tag,
  Typography,
  Upload,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  type DatasetVersionItem,
  type FieldMapping,
  getDatasetVersions,
  getImportBatch,
  getMappings,
  getQuality,
  type ImportBatch,
  type ImportFileItem,
  type ImportResult,
  importWorkbook,
  previewWorkbook,
  publishDatasetVersion,
  type QualityCheckItem,
  registerJdbc,
  runQuality,
  saveMappings,
  uploadWorkbookBatch,
  type WorkbookPreview,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const SEMANTIC_OPTIONS = [
  'net_revenue',
  'gross_profit',
  'contribution',
  'receivable_amount',
  'overdue_days',
  'on_time',
  'delivered',
  'order_line',
].map((value) => ({ value, label: value }));

function rowObject(values: string[]) {
  return Object.fromEntries(
    values.map((value, index) => [String(index), value]),
  );
}

function batchStatusColor(status?: string) {
  switch ((status ?? '').toUpperCase()) {
    case 'SUCCEEDED':
      return 'green';
    case 'PARTIAL':
      return 'orange';
    case 'FAILED':
      return 'red';
    case 'RUNNING':
      return 'blue';
    default:
      return 'default';
  }
}

function batchStatusLabel(t: (id: string) => string, status?: string) {
  if (!status) return '-';
  return t(`pages.datasources.batch.status.${status.toUpperCase()}`);
}

export default function DataSourcesPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [preview, setPreview] = useState<WorkbookPreview | null>(null);
  const [file, setFile] = useState<File | null>(null);
  const [result, setResult] = useState<ImportResult | null>(null);
  const [activeVersionId, setActiveVersionId] = useState<number>(() => {
    const raw = localStorage.getItem('insight.datasetVersionId');
    const value = raw ? Number(raw) : 0;
    return Number.isFinite(value) && value > 0 ? value : 0;
  });
  const [loading, setLoading] = useState(false);
  const [importing, setImporting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [importError, setImportError] = useState<string | null>(null);
  const [mappings, setMappings] = useState<FieldMapping[]>([]);
  const [mappingSaving, setMappingSaving] = useState(false);
  const [mappingMessage, setMappingMessage] = useState<string | null>(null);
  const [quality, setQuality] = useState<QualityCheckItem[]>([]);
  const [qualityBusy, setQualityBusy] = useState(false);
  const [qualityMessage, setQualityMessage] = useState<string | null>(null);
  const [jdbc, setJdbc] = useState({
    name: '',
    url: '',
    username: '',
    passwordEnv: '',
    table: '',
    columns: '',
  });
  const [jdbcBusy, setJdbcBusy] = useState(false);
  const [jdbcMessage, setJdbcMessage] = useState<string | null>(null);
  const [versions, setVersions] = useState<DatasetVersionItem[]>([]);
  const [versionMessage, setVersionMessage] = useState<string | null>(null);
  const [batchFiles, setBatchFiles] = useState<File[]>([]);
  const [batch, setBatch] = useState<ImportBatch | null>(null);
  const [batchBusy, setBatchBusy] = useState(false);
  const [batchError, setBatchError] = useState<string | null>(null);
  const [importAllSheets, setImportAllSheets] = useState(true);
  const [batchPeriod, setBatchPeriod] = useState(
    localStorage.getItem('insight.period') ?? '',
  );
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);

  const batchTerminal =
    batch != null && ['SUCCEEDED', 'PARTIAL', 'FAILED'].includes(batch.status);

  useEffect(() => {
    if (!batch || batchTerminal || !token) return undefined;
    const timer = window.setInterval(() => {
      getImportBatch(token, batch.id)
        .then((next) => {
          setBatch(next);
          if (['SUCCEEDED', 'PARTIAL', 'FAILED'].includes(next.status)) {
            loadVersions();
          }
        })
        .catch(() => {
          // Keep polling; the batch endpoint may be briefly unavailable.
        });
    }, 2000);
    return () => window.clearInterval(timer);
  }, [batch?.id, batch?.status, batchTerminal, token]);

  const selectFiles = (next: File[]) => {
    setBatchFiles((previous) => {
      const merged = [...previous];
      for (const file of next) {
        if (
          !merged.some(
            (item) => item.name === file.name && item.size === file.size,
          )
        ) {
          merged.push(file);
        }
      }
      return merged;
    });
    setBatchError(null);
    if (next[0]) {
      void handleFile(next[0]);
    }
  };

  const startBatch = async () => {
    if (!token || batchFiles.length === 0) return;
    setBatchBusy(true);
    setBatchError(null);
    try {
      const created = await uploadWorkbookBatch(token, batchFiles, {
        period: batchPeriod.trim() || undefined,
        importAllSheets,
      });
      setBatch(created);
      setBatchFiles([]);
    } catch {
      setBatchError(t('pages.datasources.batchStartFailed'));
    } finally {
      setBatchBusy(false);
    }
  };

  const applyBatchResult = async (versionId?: number | null) => {
    if (!token || !versionId) return;
    localStorage.setItem('insight.datasetVersionId', String(versionId));
    setActiveVersionId(versionId);
    try {
      setMappings(await getMappings(token, versionId));
    } catch {
      setMappings([]);
    }
    try {
      setQuality(await getQuality(token, versionId));
    } catch {
      setQuality([]);
    }
  };

  const loadVersions = () => {
    if (!token) return;
    getDatasetVersions(token)
      .then(setVersions)
      .catch(() => setVersionMessage(t('pages.datasources.versionFailed')));
  };

  const publishVersion = async (id: number) => {
    if (!token) return;
    try {
      await publishDatasetVersion(token, id);
      localStorage.setItem('insight.datasetVersionId', String(id));
      setActiveVersionId(id);
      setVersionMessage(t('pages.datasources.publishDone'));
      loadVersions();
    } catch {
      setVersionMessage(t('pages.datasources.versionFailed'));
    }
  };

  useEffect(() => {
    loadVersions();
  }, [token]);

  useEffect(() => {
    if (!token || !activeVersionId) {
      return;
    }
    let cancelled = false;
    getMappings(token, activeVersionId)
      .then((items) => {
        if (!cancelled) setMappings(items);
      })
      .catch(() => {
        // Keep the previous mapping table; the user can retry by importing again.
      });
    getQuality(token, activeVersionId)
      .then((items) => {
        if (!cancelled) setQuality(items);
      })
      .catch(() => {
        // Quality results are optional until the first check runs.
      });
    return () => {
      cancelled = true;
    };
  }, [token, activeVersionId]);

  const handleFile = async (file: File) => {
    if (!token) {
      setError(t('pages.datasources.noToken'));
      return;
    }
    setFile(file);
    setResult(null);
    setImportError(null);
    setMappings([]);
    setMappingMessage(null);
    setLoading(true);
    setError(null);
    try {
      setPreview(await previewWorkbook(token, file));
    } catch {
      setError(t('pages.datasources.failed'));
    } finally {
      setLoading(false);
    }
  };

  const handleImport = async () => {
    if (!token || !file) {
      setImportError(t('pages.datasources.noToken'));
      return;
    }
    setImporting(true);
    setImportError(null);
    try {
      const imported = await importWorkbook(token, file, {
        sheet: preview?.sheets[0]?.name,
      });
      localStorage.setItem(
        'insight.datasetVersionId',
        String(imported.datasetVersionId),
      );
      setResult(imported);
      setActiveVersionId(imported.datasetVersionId);
      loadVersions();
      try {
        setMappings(await getMappings(token, imported.datasetVersionId));
        setMappingMessage(null);
      } catch {
        setMappings([]);
        setMappingMessage(t('pages.datasources.mappingFailed'));
      }
    } catch {
      setImportError(t('pages.datasources.importFailed'));
    } finally {
      setImporting(false);
    }
  };

  const persistMappings = async () => {
    if (!token || !activeVersionId) {
      return;
    }
    setMappingSaving(true);
    setMappingMessage(null);
    try {
      setMappings(await saveMappings(token, activeVersionId, mappings));
      setMappingMessage(t('pages.datasources.mappingSaved'));
    } catch {
      setMappingMessage(t('pages.datasources.mappingFailed'));
    } finally {
      setMappingSaving(false);
    }
  };

  const checkQuality = async () => {
    if (!token || !activeVersionId) {
      return;
    }
    setQualityBusy(true);
    setQualityMessage(null);
    try {
      setQuality(await runQuality(token, activeVersionId));
      setQualityMessage(t('pages.datasources.qualityDone'));
    } catch {
      setQualityMessage(t('pages.datasources.qualityFailed'));
    } finally {
      setQualityBusy(false);
    }
  };

  const submitJdbc = async () => {
    if (!token) {
      return;
    }
    setJdbcBusy(true);
    setJdbcMessage(null);
    try {
      const saved = await registerJdbc(token, {
        ...jdbc,
        columns: jdbc.columns
          .split(',')
          .map((item) => item.trim())
          .filter(Boolean),
      });
      setJdbcMessage(t('pages.datasources.jdbcQueued', { job: saved.job.id }));
    } catch {
      setJdbcMessage(t('pages.datasources.jdbcFailed'));
    } finally {
      setJdbcBusy(false);
    }
  };

  return (
    <PageShell
      title={t('menu.datasources')}
      description={t('pages.datasources.description')}
    >
      <Upload.Dragger
        accept=".xlsx,.xls"
        multiple
        showUploadList={false}
        beforeUpload={(file) => {
          selectFiles([file as File]);
          return false;
        }}
      >
        <p className="ant-upload-drag-icon">
          <InboxOutlined />
        </p>
        <p className="ant-upload-text">{t('pages.datasources.batch.upload')}</p>
        <p className="ant-upload-hint">
          {t('pages.datasources.batch.uploadHint')}
        </p>
      </Upload.Dragger>

      {batchFiles.length ? (
        <div style={{ marginTop: 12 }}>
          <Space wrap size={6}>
            <Typography.Text type="secondary">
              {t('pages.datasources.batch.selected', {
                count: batchFiles.length,
              })}
            </Typography.Text>
            {batchFiles.map((file) => (
              <Tag
                key={`${file.name}-${file.size}`}
                closable
                onClose={() =>
                  setBatchFiles((previous) =>
                    previous.filter(
                      (item) =>
                        item.name !== file.name || item.size !== file.size,
                    ),
                  )
                }
              >
                {file.name}
              </Tag>
            ))}
            <Button type="link" size="small" onClick={() => setBatchFiles([])}>
              {t('pages.datasources.batch.clear')}
            </Button>
          </Space>
        </div>
      ) : null}

      <Space wrap style={{ marginTop: 12 }} size={12}>
        <Checkbox
          checked={importAllSheets}
          onChange={(event) => setImportAllSheets(event.target.checked)}
        >
          {t('pages.datasources.batch.allSheets')}
        </Checkbox>
        <Input
          value={batchPeriod}
          onChange={(event) => setBatchPeriod(event.target.value)}
          placeholder={t('pages.datasources.batch.periodPlaceholder')}
          style={{ width: 170 }}
        />
        <Button
          type="primary"
          loading={batchBusy}
          disabled={batchFiles.length === 0}
          onClick={() => void startBatch()}
        >
          {t('pages.datasources.batch.start')}
        </Button>
      </Space>
      <Typography.Paragraph type="secondary" style={{ marginTop: 6 }}>
        {t('pages.datasources.batch.hint')}
      </Typography.Paragraph>

      {batchError ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginTop: 16 }}
          title={t('pages.datasources.batch.failedTitle')}
          description={batchError}
        />
      ) : null}

      {error ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginTop: 16 }}
          title={t('pages.datasources.failedTitle')}
          description={error}
        />
      ) : null}

      {batch ? (
        <div style={{ marginTop: 16 }}>
          <Space size={10} wrap>
            <Typography.Title level={5} style={{ margin: 0 }}>
              {t('pages.datasources.batch.title', { id: batch.id })}
            </Typography.Title>
            <Tag color={batchStatusColor(batch.status)}>
              {batchStatusLabel(t, batch.status)}
            </Tag>
            <Typography.Text type="secondary">
              {t('pages.datasources.batch.summary', {
                succeeded: batch.succeededFiles,
                failed: batch.failedFiles,
                total: batch.totalFiles,
              })}
            </Typography.Text>
          </Space>
          <Progress
            percent={
              batch.totalFiles
                ? Math.round(
                    ((batch.succeededFiles + batch.failedFiles) /
                      batch.totalFiles) *
                      100,
                  )
                : 0
            }
            status={
              batch.status === 'FAILED'
                ? 'exception'
                : batchTerminal
                  ? 'success'
                  : 'active'
            }
            style={{ marginTop: 10, maxWidth: 520 }}
          />
          {batch.message ? (
            <div>
              <Typography.Text type="secondary">
                {batch.message}
              </Typography.Text>
            </div>
          ) : null}
          <Table
            style={{ marginTop: 12 }}
            size="small"
            rowKey="id"
            pagination={false}
            dataSource={batch.files}
            expandable={{
              expandedRowRender: (file: ImportFileItem) => (
                <Table
                  size="small"
                  rowKey="id"
                  pagination={false}
                  dataSource={file.results}
                  locale={{
                    emptyText: t('pages.datasources.batch.noSheets'),
                  }}
                  columns={[
                    {
                      title: t('pages.datasources.batch.sheet'),
                      dataIndex: 'sheetName',
                    },
                    {
                      title: t('common.status'),
                      dataIndex: 'status',
                      width: 120,
                      render: (value: string) => (
                        <Tag color={batchStatusColor(value)}>
                          {batchStatusLabel(t, value)}
                        </Tag>
                      ),
                    },
                    {
                      title: t('pages.datasources.rowCount'),
                      dataIndex: 'rowCount',
                      width: 100,
                    },
                    {
                      title: t('pages.datasources.version'),
                      dataIndex: 'version',
                      width: 140,
                      render: (value: string | null) => value ?? '-',
                    },
                    {
                      title: t('pages.datasources.batch.error'),
                      dataIndex: 'message',
                      ellipsis: true,
                    },
                    {
                      title: '',
                      width: 140,
                      render: (_, row) =>
                        row.status === 'SUCCEEDED' && row.datasetVersionId ? (
                          <Button
                            type="link"
                            size="small"
                            onClick={() =>
                              void applyBatchResult(row.datasetVersionId)
                            }
                          >
                            {t('pages.datasources.batch.useVersion')}
                          </Button>
                        ) : null,
                    },
                  ]}
                />
              ),
            }}
            columns={[
              {
                title: t('pages.datasources.batch.fileName'),
                dataIndex: 'fileName',
                ellipsis: true,
              },
              {
                title: t('common.status'),
                dataIndex: 'status',
                width: 120,
                render: (value: string) => (
                  <Tag color={batchStatusColor(value)}>
                    {batchStatusLabel(t, value)}
                  </Tag>
                ),
              },
              {
                title: t('pages.datasources.batch.sheets'),
                width: 130,
                render: (_, row) =>
                  `${row.sheetsSucceeded}/${row.sheetsTotal}` +
                  (row.sheetsFailed ? ` (${row.sheetsFailed})` : ''),
              },
              {
                title: t('pages.datasources.rowCount'),
                width: 100,
                render: (_, row) =>
                  row.results.reduce(
                    (total, item) => total + (item.rowCount || 0),
                    0,
                  ),
              },
              {
                title: t('pages.datasources.batch.error'),
                dataIndex: 'message',
                ellipsis: true,
              },
            ]}
          />
        </div>
      ) : null}

      {preview ? (
        <Space style={{ marginTop: 16 }}>
          <Button loading={importing} onClick={handleImport}>
            {t('pages.datasources.batch.singleImport')}
          </Button>
        </Space>
      ) : null}

      {importError ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginTop: 16 }}
          title={t('pages.datasources.importFailedTitle')}
          description={importError}
        />
      ) : null}

      {result ? (
        <Alert
          type="success"
          showIcon
          style={{ marginTop: 16 }}
          title={t('pages.datasources.importSuccess')}
          description={t('pages.datasources.importSuccessDesc', {
            rows: result.rowCount,
            version: result.version,
            id: result.datasetVersionId,
          })}
        />
      ) : null}

      {versions.length > 0 ? (
        <div style={{ marginTop: 20 }}>
          <Typography.Title level={5}>
            {t('pages.datasources.versionsTitle')}
          </Typography.Title>
          {versionMessage ? (
            <Typography.Text type="secondary">{versionMessage}</Typography.Text>
          ) : null}
          <Table
            size="small"
            rowKey="id"
            pagination={false}
            dataSource={versions}
            locale={{ emptyText: t('pages.datasources.emptyVersions') }}
            columns={[
              {
                title: t('pages.datasources.dataset'),
                dataIndex: 'datasetName',
              },
              {
                title: t('pages.datasources.version'),
                dataIndex: 'version',
              },
              {
                title: t('pages.datasources.rowCount'),
                dataIndex: 'rowCount',
                width: 100,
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
              {
                title: '',
                width: 120,
                render: (_, row) => (
                  <Button
                    type="link"
                    size="small"
                    onClick={() => void publishVersion(row.id)}
                  >
                    {t('pages.datasources.publish')}
                  </Button>
                ),
              },
            ]}
          />
        </div>
      ) : null}

      {activeVersionId ? (
        <div style={{ marginTop: 20 }}>
          <Typography.Title level={5}>
            {t('pages.datasources.mappingsTitle')}
          </Typography.Title>
          <Table
            size="small"
            rowKey="physicalColumn"
            pagination={false}
            dataSource={mappings}
            columns={[
              {
                title: t('pages.datasources.physicalColumn'),
                dataIndex: 'physicalColumn',
              },
              {
                title: t('pages.datasources.semanticField'),
                dataIndex: 'semanticField',
                width: 240,
                render: (value: string, _row, index) => (
                  <Select
                    value={value}
                    options={SEMANTIC_OPTIONS}
                    style={{ width: '100%' }}
                    onChange={(next: string) =>
                      setMappings((previous) =>
                        previous.map((item, itemIndex) =>
                          itemIndex === index
                            ? { ...item, semanticField: next }
                            : item,
                        ),
                      )
                    }
                  />
                ),
              },
              {
                title: t('pages.datasources.type'),
                dataIndex: 'dataType',
                width: 120,
                render: (value: string) => <Tag>{value}</Tag>,
              },
            ]}
          />
          <Space style={{ marginTop: 12 }}>
            <Button loading={mappingSaving} onClick={persistMappings}>
              {t('pages.datasources.saveMappings')}
            </Button>
            {mappingMessage ? (
              <Typography.Text type="secondary">
                {mappingMessage}
              </Typography.Text>
            ) : null}
          </Space>
        </div>
      ) : null}

      {activeVersionId ? (
        <div style={{ marginTop: 20 }}>
          <Typography.Title level={5}>
            {t('pages.datasources.qualityTitle')}
          </Typography.Title>
          <Space style={{ marginBottom: 12 }}>
            <Button loading={qualityBusy} onClick={checkQuality}>
              {t('pages.datasources.qualityRun')}
            </Button>
            {qualityMessage ? (
              <Typography.Text type="secondary">
                {qualityMessage}
              </Typography.Text>
            ) : null}
          </Space>
          <Table
            size="small"
            rowKey="checkType"
            pagination={false}
            dataSource={quality}
            locale={{ emptyText: t('pages.datasources.qualityEmpty') }}
            columns={[
              {
                title: t('pages.datasources.qualityType'),
                dataIndex: 'checkType',
              },
              {
                title: t('pages.datasources.qualityStatus'),
                dataIndex: 'status',
                width: 100,
                render: (value: string) => (
                  <Tag color={value === 'PASS' ? 'green' : 'orange'}>
                    {value}
                  </Tag>
                ),
              },
              {
                title: t('pages.datasources.qualityDetail'),
                dataIndex: 'detail',
                ellipsis: true,
              },
            ]}
          />
        </div>
      ) : null}

      <Divider />
      <Typography.Title level={5}>
        {t('pages.datasources.jdbcTitle')}
      </Typography.Title>
      <Typography.Paragraph type="secondary">
        {t('pages.datasources.jdbcHint')}
      </Typography.Paragraph>
      <Space orientation="vertical" style={{ width: 420, marginBottom: 12 }}>
        <Input
          value={jdbc.name}
          onChange={(event) => setJdbc({ ...jdbc, name: event.target.value })}
          placeholder={t('pages.datasources.jdbcName')}
        />
        <Input
          value={jdbc.url}
          onChange={(event) => setJdbc({ ...jdbc, url: event.target.value })}
          placeholder="jdbc:postgresql://host:5432/db"
        />
        <Input
          value={jdbc.username}
          onChange={(event) =>
            setJdbc({ ...jdbc, username: event.target.value })
          }
          placeholder={t('pages.datasources.jdbcUsername')}
        />
        <Input
          value={jdbc.passwordEnv}
          onChange={(event) =>
            setJdbc({ ...jdbc, passwordEnv: event.target.value })
          }
          placeholder={t('pages.datasources.jdbcPasswordEnv')}
        />
        <Input
          value={jdbc.table}
          onChange={(event) => setJdbc({ ...jdbc, table: event.target.value })}
          placeholder={t('pages.datasources.jdbcTable')}
        />
        <Input
          value={jdbc.columns}
          onChange={(event) =>
            setJdbc({ ...jdbc, columns: event.target.value })
          }
          placeholder={t('pages.datasources.jdbcColumns')}
        />
        <Space>
          <Button type="primary" loading={jdbcBusy} onClick={submitJdbc}>
            {t('pages.datasources.jdbcSync')}
          </Button>
          {jdbcMessage ? (
            <Typography.Text type="secondary">{jdbcMessage}</Typography.Text>
          ) : null}
        </Space>
      </Space>

      <Spin spinning={loading}>
        {preview ? (
          <div style={{ marginTop: 20 }}>
            <Typography.Title level={5}>{preview.fileName}</Typography.Title>
            {preview.sheets.map((sheet) => (
              <div key={sheet.name} style={{ marginBottom: 20 }}>
                <Space style={{ marginBottom: 8 }}>
                  <Typography.Text strong>{sheet.name}</Typography.Text>
                  <Tag>{`${sheet.rowCount} ${t('pages.datasources.rows')}`}</Tag>
                </Space>
                <Table
                  size="small"
                  rowKey={(_, index) => String(index)}
                  pagination={false}
                  scroll={{ x: 'max-content' }}
                  columns={sheet.headers.map((header, index) => ({
                    title: header,
                    dataIndex: String(index),
                  }))}
                  dataSource={sheet.rows.map((row) => rowObject(row))}
                />
                <Table
                  size="small"
                  style={{ marginTop: 8 }}
                  rowKey="name"
                  pagination={false}
                  columns={[
                    {
                      title: t('pages.datasources.column'),
                      dataIndex: 'name',
                    },
                    {
                      title: t('pages.datasources.type'),
                      dataIndex: 'type',
                      width: 120,
                      render: (value: string) => <Tag>{value}</Tag>,
                    },
                  ]}
                  dataSource={sheet.columns}
                />
              </div>
            ))}
          </div>
        ) : null}
      </Spin>
    </PageShell>
  );
}
