import { InboxOutlined } from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import {
  Alert,
  App,
  Button,
  Checkbox,
  Input,
  Modal,
  Progress,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Typography,
  Upload,
} from 'antd';
import { useEffect, useState } from 'react';
import { LedgerImportPanel } from '@/components/LedgerImportPanel';
import { MonthlyReleasePanel } from '@/components/MonthlyReleasePanel';
import { PageShell } from '@/components/PageShell';
import {
  SalesReconciliation,
  WorkbookReview,
} from '@/components/WorkbookReview';
import {
  BUSINESS_TABLES,
  type DatasetVersionItem,
  type DatasourceItem,
  type FieldMapping,
  getDatasetVersions,
  getDatasources,
  getImportBatch,
  getMappings,
  getQuality,
  getReleaseCheck,
  type ImportBatch,
  type ImportFileItem,
  publishDatasetVersion,
  publishDatasetVersions,
  type QualityCheckItem,
  type ReleaseCheck,
  registerJdbc,
  runQuality,
  type SalesMapping,
  saveMappings,
  uploadWorkbookBatch,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const KNOWN_SEMANTIC_FIELDS = [
  'net_revenue',
  'gross_profit',
  'contribution',
  'receivable_amount',
  'overdue_days',
  'on_time',
  'delivered',
  'order_line',
];

const isMonthly = (version?: DatasetVersionItem) =>
  version?.tableType === 'monthly' ||
  BUSINESS_TABLES.some((type) => type === version?.tableType);

const UNMAPPED_OPTION = '__unmapped__';

function isUnmappedSemantic(value?: string) {
  return Boolean(value?.startsWith('unmapped_'));
}

function apiErrorMessage(error: unknown, fallback: string) {
  const candidate = error as {
    response?: { data?: { message?: string } };
    data?: { message?: string };
    message?: string;
  } | null;
  return (
    candidate?.response?.data?.message ||
    candidate?.data?.message ||
    candidate?.message ||
    fallback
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
  const { message } = App.useApp();
  const token = shell.getToken();
  const [activeTab, setActiveTab] = useState('excel');
  const [activeVersionId, setActiveVersionId] = useState<number>(() => {
    const raw = localStorage.getItem('insight.datasetVersionId');
    const value = raw ? Number(raw) : 0;
    return Number.isFinite(value) && value > 0 ? value : 0;
  });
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
  const activeSource = versions.find((row) => row.id === activeVersionId);
  const lockedMapping = isMonthly(activeSource);
  const [selectedVersionIds, setSelectedVersionIds] = useState<number[]>([]);
  const [versionMessage, setVersionMessage] = useState<string | null>(null);
  const [releaseCheck, setReleaseCheck] = useState<ReleaseCheck | null>(null);
  const [releaseOpen, setReleaseOpen] = useState(false);
  const [releaseLoading, setReleaseLoading] = useState(false);
  const [datasources, setDatasources] = useState<DatasourceItem[]>([]);
  const [batchFiles, setBatchFiles] = useState<File[]>([]);
  const [decisions, setDecisions] = useState(
    new Map<File, SalesMapping | null>(),
  );
  const ready =
    Boolean(token) &&
    batchFiles.length > 0 &&
    batchFiles.every((file) => decisions.has(file));
  const hasGeneric =
    !batchFiles.length ||
    batchFiles.some((file) => decisions.get(file) === null);
  const decide = (file: File, value: SalesMapping | null | undefined) => {
    setDecisions((previous) => {
      const updated = new Map(previous);
      if (value === undefined) updated.delete(file);
      else updated.set(file, value);
      return updated;
    });
  };
  const clearFiles = () => {
    setBatchFiles([]);
    setDecisions(new Map());
    setBatchError(null);
  };
  const [batch, setBatch] = useState<ImportBatch | null>(null);
  const [batchBusy, setBatchBusy] = useState(false);
  const [batchError, setBatchError] = useState<string | null>(null);
  const [uploadPercent, setUploadPercent] = useState(0);
  const [overlayDismissed, setOverlayDismissed] = useState(false);
  const [importAllSheets, setImportAllSheets] = useState(true);
  const [batchPeriod, setBatchPeriod] = useState(
    localStorage.getItem('insight.period') ?? '',
  );
  const [batchPackCode, setBatchPackCode] = useState(
    String(shell.appConfig?.packCode ?? 'manufacturing'),
  );
  const [autoBindPack, setAutoBindPack] = useState(true);
  const t = (id: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id }, values);

  const batchTerminal =
    batch != null && ['SUCCEEDED', 'PARTIAL', 'FAILED'].includes(batch.status);
  const processingDone = batch ? batch.succeededFiles + batch.failedFiles : 0;
  const processingPercent = batch?.totalFiles
    ? Math.round((processingDone / batch.totalFiles) * 100)
    : 0;
  const overlayVisible =
    !overlayDismissed && (batchBusy || (batch != null && !batchTerminal));
  const overlayPercent = batchBusy ? uploadPercent : processingPercent;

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
  };

  const startBatch = async () => {
    if (!token || !ready) return;
    setBatchBusy(true);
    setBatchError(null);
    setUploadPercent(0);
    setOverlayDismissed(false);
    try {
      const created = await uploadWorkbookBatch(token, batchFiles, {
        period: batchPeriod.trim() || undefined,
        importAllSheets: hasGeneric && importAllSheets,
        packCode: hasGeneric ? batchPackCode.trim() || undefined : undefined,
        autoBindPack: hasGeneric && autoBindPack,
        salesMappings: batchFiles.map((file) => decisions.get(file) ?? null),
        onProgress: (percent) => setUploadPercent(percent),
      });
      setUploadPercent(100);
      setBatch(created);
      clearFiles();
    } catch (error: any) {
      setBatchError(
        apiErrorMessage(error, t('pages.datasources.batch.startFailed')),
      );
    } finally {
      setBatchBusy(false);
    }
  };

  const applyBatchResult = async (versionId?: number | null) => {
    if (!token || !versionId) return;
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

  const loadDatasources = () => {
    if (!token) return;
    getDatasources(token)
      .then(setDatasources)
      .catch(() => setDatasources([]));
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

  const publishSelected = async () => {
    if (!token || selectedVersionIds.length === 0) return;
    try {
      const result = await publishDatasetVersions(token, selectedVersionIds);
      setVersionMessage(
        t('pages.datasources.publishBatchDone', {
          published: result.published,
          skipped: result.skipped,
          failed: result.failed,
        }),
      );
      setSelectedVersionIds([]);
      loadVersions();
    } catch (error: any) {
      setVersionMessage(
        apiErrorMessage(error, t('pages.datasources.versionFailed')),
      );
    }
  };

  const checkRelease = async (id: number) => {
    if (!token) return;
    setReleaseLoading(true);
    try {
      setReleaseCheck(await getReleaseCheck(token, id));
      setReleaseOpen(true);
    } catch {
      setVersionMessage(t('pages.datasources.releaseCheckFailed'));
    } finally {
      setReleaseLoading(false);
    }
  };

  useEffect(() => {
    loadVersions();
  }, [token]);

  useEffect(() => {
    loadDatasources();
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

  const persistMappings = async () => {
    if (!token || !activeVersionId) {
      return;
    }
    setMappingSaving(true);
    setMappingMessage(null);
    try {
      setMappings(
        await saveMappings(
          token,
          activeVersionId,
          mappings.map((item) => ({
            ...item,
            label: item.label || item.physicalColumn,
          })),
        ),
      );
      setMappingMessage(t('pages.datasources.mappingSaved'));
    } catch (error: any) {
      setMappingMessage(
        apiErrorMessage(error, t('pages.datasources.mappingFailed')),
      );
    } finally {
      setMappingSaving(false);
    }
  };

  const changeSemanticField = (index: number, next: string) => {
    setMappings((previous) => {
      if (next === UNMAPPED_OPTION) {
        const used = new Set(previous.map((item) => item.semanticField));
        let candidate = `unmapped_${index + 1}`;
        let suffix = 2;
        while (used.has(candidate)) {
          candidate = `unmapped_${index + 1}_${suffix}`;
          suffix += 1;
        }
        return previous.map((item, itemIndex) =>
          itemIndex === index ? { ...item, semanticField: candidate } : item,
        );
      }
      if (
        previous.some(
          (item, itemIndex) =>
            itemIndex !== index && item.semanticField === next,
        )
      ) {
        message.warning(t('pages.datasources.mappingDuplicate'));
        return previous;
      }
      return previous.map((item, itemIndex) =>
        itemIndex === index ? { ...item, semanticField: next } : item,
      );
    });
  };

  const semanticOptions = (row: FieldMapping, index: number) => {
    const used = new Set(
      mappings
        .filter((_, itemIndex) => itemIndex !== index)
        .map((item) => item.semanticField),
    );
    const options = KNOWN_SEMANTIC_FIELDS.map((value) => ({
      value,
      label: value,
      disabled: used.has(value),
    }));
    options.push({
      value: UNMAPPED_OPTION,
      label: t('pages.datasources.unmapped'),
      disabled: false,
    });
    if (
      isUnmappedSemantic(row.semanticField) &&
      !options.some((item) => item.value === row.semanticField)
    ) {
      options.push({
        value: row.semanticField,
        label: t('pages.datasources.unmapped'),
        disabled: false,
      });
    }
    return options;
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
      loadDatasources();
    } catch (error: any) {
      setJdbcMessage(apiErrorMessage(error, t('pages.datasources.jdbcFailed')));
    } finally {
      setJdbcBusy(false);
    }
  };

  const jdbcPanel = (
    <>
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
      <Typography.Title level={5} style={{ marginTop: 16 }}>
        {t('pages.datasources.datasourcesTitle')}
      </Typography.Title>
      <Table
        size="small"
        rowKey="id"
        pagination={false}
        dataSource={datasources}
        locale={{ emptyText: t('pages.datasources.emptyDatasources') }}
        columns={[
          {
            title: t('pages.datasources.jdbcName'),
            dataIndex: 'name',
          },
          {
            title: t('pages.datasources.jdbcType'),
            dataIndex: 'sourceType',
            width: 120,
          },
          {
            title: t('common.status'),
            dataIndex: 'status',
            width: 120,
            render: (value: string) => <Tag>{value}</Tag>,
          },
          {
            title: t('pages.datasources.importer'),
            dataIndex: 'createdByName',
            width: 140,
            render: (value: string | undefined) => value || '-',
          },
          {
            title: t('common.createdAt'),
            dataIndex: 'createdAt',
            width: 180,
          },
        ]}
      />
    </>
  );

  return (
    <PageShell
      title={t('pages.datasources.title')}
      description={t('pages.datasources.description')}
    >
      {overlayVisible ? (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 1100,
            background: 'rgba(15, 23, 42, 0.28)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          <div
            style={{
              width: 440,
              background: '#fff',
              borderRadius: 12,
              padding: 24,
              boxShadow: '0 12px 40px rgba(0, 0, 0, 0.18)',
            }}
          >
            <Typography.Title level={5} style={{ marginTop: 0 }}>
              {batchBusy
                ? t('pages.datasources.uploading')
                : t('pages.datasources.processing')}
            </Typography.Title>
            <Progress
              percent={overlayPercent}
              status={
                batchBusy
                  ? 'active'
                  : batch?.status === 'FAILED'
                    ? 'exception'
                    : 'normal'
              }
            />
            <Typography.Text type="secondary">
              {batchBusy
                ? t('pages.datasources.uploadingHint', {
                    count: batchFiles.length,
                  })
                : t('pages.datasources.processingHint', {
                    done: processingDone,
                    total: batch?.totalFiles ?? 0,
                  })}
            </Typography.Text>
            {!batchBusy ? (
              <div style={{ marginTop: 16, textAlign: 'right' }}>
                <Button size="small" onClick={() => setOverlayDismissed(true)}>
                  {t('pages.datasources.runInBackground')}
                </Button>
              </div>
            ) : null}
          </div>
        </div>
      ) : null}
      <Tabs
        activeKey={activeTab}
        onChange={setActiveTab}
        items={[
          {
            key: 'excel',
            label: t('pages.datasources.tab.excel'),
            children: (
              <>
                <Upload.Dragger
                  accept=".xlsx,.xls"
                  multiple
                  disabled={batchBusy}
                  showUploadList={false}
                  beforeUpload={(file) => {
                    selectFiles([file as File]);
                    return false;
                  }}
                >
                  <p className="ant-upload-drag-icon">
                    <InboxOutlined />
                  </p>
                  <p className="ant-upload-text">
                    {t('pages.datasources.batch.upload')}
                  </p>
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
                          closable={!batchBusy}
                          onClose={() => {
                            decide(file, undefined);
                            setBatchFiles((previous) =>
                              previous.filter(
                                (item) =>
                                  item.name !== file.name ||
                                  item.size !== file.size,
                              ),
                            );
                          }}
                        >
                          {file.name}
                        </Tag>
                      ))}
                      <Button
                        type="link"
                        size="small"
                        disabled={batchBusy}
                        onClick={clearFiles}
                      >
                        {t('pages.datasources.sales.cancel')}
                      </Button>
                    </Space>
                  </div>
                ) : null}

                {batchFiles.map((file) => (
                  <WorkbookReview
                    key={`${file.name}-${file.size}`}
                    file={file}
                    token={token}
                    period={batchPeriod}
                    onDecision={(decision) => decide(file, decision)}
                  />
                ))}
                <Space wrap style={{ marginTop: 12 }} size={12}>
                  <Input
                    value={batchPeriod}
                    onChange={(event) => setBatchPeriod(event.target.value)}
                    placeholder={t('pages.datasources.batch.periodPlaceholder')}
                    style={{ width: 170 }}
                  />
                  {hasGeneric ? (
                    <>
                      <Checkbox
                        checked={importAllSheets}
                        onChange={(event) =>
                          setImportAllSheets(event.target.checked)
                        }
                      >
                        {t('pages.datasources.batch.allSheets')}
                      </Checkbox>
                      <Input
                        value={batchPackCode}
                        onChange={(event) =>
                          setBatchPackCode(event.target.value)
                        }
                        placeholder={t(
                          'pages.datasources.batch.packCodePlaceholder',
                        )}
                        style={{ width: 200 }}
                      />
                      <Checkbox
                        checked={autoBindPack}
                        onChange={(event) =>
                          setAutoBindPack(event.target.checked)
                        }
                      >
                        {t('pages.datasources.batch.autoBindPack')}
                      </Checkbox>
                    </>
                  ) : null}
                  <Button
                    type="primary"
                    loading={batchBusy}
                    disabled={!ready}
                    onClick={() => void startBatch()}
                  >
                    {t('pages.datasources.sales.confirm')}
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
                      {batch.createdByName ? (
                        <Typography.Text type="secondary">
                          {t('pages.datasources.importer')}:{' '}
                          {batch.createdByName}
                        </Typography.Text>
                      ) : null}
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
                          <>
                            {file.results[0] &&
                            (file.salesSummary ||
                              file.monthlySummaries?.length) ? (
                              <SalesReconciliation
                                sheet={file.results[0].sheetName}
                                summary={file.salesSummary}
                                summaries={file.monthlySummaries}
                              />
                            ) : null}
                            <Table
                              size="small"
                              rowKey="id"
                              pagination={false}
                              dataSource={file.results}
                              locale={{
                                emptyText: t(
                                  'pages.datasources.batch.noSheets',
                                ),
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
                                  render: (value: string | null) =>
                                    value ?? '-',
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
                                    row.status === 'SUCCEEDED' &&
                                    row.datasetVersionId ? (
                                      <Space size={0}>
                                        <Button
                                          type="link"
                                          size="small"
                                          onClick={() =>
                                            void applyBatchResult(
                                              row.datasetVersionId,
                                            )
                                          }
                                        >
                                          {t(
                                            'pages.datasources.batch.useVersion',
                                          )}
                                        </Button>
                                        {isMonthly(
                                          versions.find(
                                            (item) =>
                                              item.id === row.datasetVersionId,
                                          ),
                                        ) ? (
                                          <Typography.Text type="secondary">
                                            {t(
                                              'pages.datasources.monthly.review',
                                            )}
                                          </Typography.Text>
                                        ) : (
                                          <Button
                                            type="link"
                                            size="small"
                                            onClick={() =>
                                              row.datasetVersionId &&
                                              void publishVersion(
                                                row.datasetVersionId,
                                              )
                                            }
                                          >
                                            {t('pages.datasources.publish')}
                                          </Button>
                                        )}
                                      </Space>
                                    ) : null,
                                },
                              ]}
                            />
                          </>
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
              </>
            ),
          },
          {
            key: 'jdbc',
            label: t('pages.datasources.tab.jdbc'),
            children: jdbcPanel,
          },
          {
            key: 'ledger',
            label: t('pages.datasources.tab.ledger'),
            children: <LedgerImportPanel />,
          },
        ]}
      />

      {token && activeTab === 'excel' ? (
        <MonthlyReleasePanel
          token={token}
          revision={`${batchTerminal ? batch?.id : ''}:${versions[0]?.id ?? ''}`}
          onPublished={loadVersions}
        />
      ) : null}

      {versions.length > 0 ? (
        <div style={{ marginTop: 20 }}>
          <Space style={{ marginBottom: 8 }}>
            <Typography.Title level={5} style={{ margin: 0 }}>
              {t('pages.datasources.versionsTitle')}
            </Typography.Title>
            <Button
              size="small"
              type="primary"
              disabled={selectedVersionIds.length === 0}
              onClick={() => void publishSelected()}
            >
              {t('pages.datasources.publishBatch', {
                count: selectedVersionIds.length,
              })}
            </Button>
          </Space>
          {versionMessage ? (
            <Typography.Text type="secondary">{versionMessage}</Typography.Text>
          ) : null}
          <Table
            size="small"
            rowKey="id"
            pagination={false}
            dataSource={versions}
            rowSelection={{
              selectedRowKeys: selectedVersionIds,
              onChange: (keys) => setSelectedVersionIds(keys.map(Number)),
              getCheckboxProps: (record) => ({
                disabled: record.status === 'PUBLISHED' || isMonthly(record),
              }),
            }}
            locale={{ emptyText: t('pages.datasources.emptyVersions') }}
            onRow={(record) => ({
              onClick: () => void applyBatchResult(record.id),
              style: {
                cursor: 'pointer',
                background:
                  activeVersionId === record.id ? '#f0f7ff' : undefined,
              },
            })}
            columns={[
              {
                title: '',
                width: 80,
                render: (_, row) =>
                  activeVersionId === row.id ? (
                    <Tag color="blue" bordered={false}>
                      {t('pages.datasources.currentVersion')}
                    </Tag>
                  ) : null,
              },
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
                title: t('pages.datasources.importer'),
                dataIndex: 'createdByName',
                width: 140,
                render: (value: string | undefined) => value || '-',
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
                width: 200,
                render: (_, row) =>
                  isMonthly(row) ? (
                    <Typography.Text type="secondary">
                      {t('pages.datasources.monthly.review')}
                    </Typography.Text>
                  ) : (
                    <Space size={0}>
                      <Button
                        type="link"
                        size="small"
                        loading={releaseLoading}
                        onClick={(event) => {
                          event.stopPropagation();
                          void checkRelease(row.id);
                        }}
                      >
                        {t('pages.datasources.releaseCheck')}
                      </Button>
                      <Button
                        type="link"
                        size="small"
                        onClick={() => void publishVersion(row.id)}
                      >
                        {t('pages.datasources.publish')}
                      </Button>
                    </Space>
                  ),
              },
            ]}
          />
        </div>
      ) : null}

      <Modal
        open={releaseOpen}
        title={t('pages.datasources.releaseCheck')}
        width={720}
        onCancel={() => setReleaseOpen(false)}
        footer={
          <Space>
            <Button onClick={() => setReleaseOpen(false)}>
              {t('common.close')}
            </Button>
            <Button
              type="primary"
              disabled={
                !releaseCheck?.passed || releaseCheck?.status === 'PUBLISHED'
              }
              onClick={() => {
                if (!releaseCheck) return;
                void publishVersion(releaseCheck.releaseId);
                setReleaseOpen(false);
              }}
            >
              {t('pages.datasources.releasePublish')}
            </Button>
          </Space>
        }
      >
        {releaseCheck ? (
          <Space orientation="vertical" size={16} style={{ width: '100%' }}>
            <Alert
              type={releaseCheck.passed ? 'success' : 'warning'}
              showIcon
              title={
                releaseCheck.passed
                  ? t('pages.datasources.releasePassed')
                  : t('pages.datasources.releaseBlocked')
              }
            />
            <Table
              size="small"
              rowKey="check"
              pagination={false}
              dataSource={releaseCheck.checks}
              columns={[
                {
                  title: t('pages.datasources.releaseCheckName'),
                  dataIndex: 'check',
                  width: 160,
                },
                {
                  title: t('pages.datasources.releaseCheckResult'),
                  dataIndex: 'passed',
                  width: 100,
                  render: (value: boolean) => (
                    <Tag color={value ? 'green' : 'red'}>
                      {value
                        ? t('pages.datasources.releaseCheckOk')
                        : t('pages.datasources.releaseCheckFail')}
                    </Tag>
                  ),
                },
                {
                  title: t('pages.datasources.releaseCheckReason'),
                  dataIndex: 'reason',
                },
              ]}
            />
            <Typography.Title level={5} style={{ margin: 0 }}>
              {t('pages.datasources.releaseImpact')}
            </Typography.Title>
            <Table
              size="small"
              rowKey="metric"
              pagination={false}
              dataSource={releaseCheck.impacts}
              columns={[
                {
                  title: t('pages.datasources.releaseMetric'),
                  dataIndex: 'metric',
                },
                {
                  title: t('pages.datasources.releaseBefore'),
                  dataIndex: 'before',
                  render: (value: number | null) => value ?? '-',
                },
                {
                  title: t('pages.datasources.releaseAfter'),
                  dataIndex: 'after',
                  render: (value: number | null) => value ?? '-',
                },
              ]}
            />
          </Space>
        ) : null}
      </Modal>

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
                title: t('pages.datasources.sourceLabel'),
                dataIndex: 'label',
                render: (value: string | undefined, row: FieldMapping) =>
                  value || row.physicalColumn,
              },
              {
                title: t('pages.datasources.physicalColumn'),
                dataIndex: 'physicalColumn',
              },
              {
                title: t('pages.datasources.semanticField'),
                dataIndex: 'semanticField',
                width: 240,
                render: (value: string, row, index) => (
                  <Select
                    value={value}
                    disabled={lockedMapping}
                    options={semanticOptions(row, index)}
                    style={{ width: '100%' }}
                    onChange={(next: string) =>
                      changeSemanticField(index, next)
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
            <Button
              disabled={lockedMapping}
              loading={mappingSaving}
              onClick={persistMappings}
            >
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
    </PageShell>
  );
}
