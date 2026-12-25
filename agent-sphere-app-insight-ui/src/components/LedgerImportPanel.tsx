import { InboxOutlined } from '@ant-design/icons';
import { useIntl } from '@umijs/max';
import {
  Alert,
  App,
  Button,
  Select,
  Space,
  Table,
  Tag,
  Typography,
  Upload,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import {
  getLedgerReview,
  importLedgerWorkbook,
  type LedgerImportResult,
  type LedgerLandedTable,
  type LedgerReview,
  publishLedgerRelease,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const NATURE_KEYS: Record<string, string> = {
  BUSINESS: 'natureBusiness',
  REGISTRATION: 'natureRegistration',
  SIMULATED_SUPPLEMENT: 'natureSimulated',
  MODEL_VERIFICATION: 'natureModel',
};
const NATURE_COLORS: Record<string, string> = {
  BUSINESS: 'blue',
  REGISTRATION: 'green',
  SIMULATED_SUPPLEMENT: 'orange',
  MODEL_VERIFICATION: 'purple',
};
const natureKey = (value?: string | null) =>
  NATURE_KEYS[value ?? 'BUSINESS'] ?? 'natureBusiness';
const natureColor = (value?: string | null) =>
  NATURE_COLORS[value ?? 'BUSINESS'] ?? 'blue';
/** Imports a multi-sheet operations ledger workbook and publishes a monthly release. */
export function LedgerImportPanel() {
  const intl = useIntl();
  const { message } = App.useApp();
  const shell = useShell();
  const token = shell.getToken();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.datasources.ledger.${key}` }, values);

  const [importing, setImporting] = useState(false);
  const [result, setResult] = useState<LedgerImportResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [review, setReview] = useState<LedgerReview | null>(null);
  const [period, setPeriod] = useState<string | undefined>(undefined);
  const [publishing, setPublishing] = useState(false);

  const loadReview = useCallback(
    async (next?: string) => {
      try {
        const loaded = await getLedgerReview(token, next);
        setReview(loaded);
        setPeriod(loaded.period ?? undefined);
      } catch {
        setReview(null);
      }
    },
    [token],
  );

  useEffect(() => {
    void loadReview();
  }, [loadReview]);

  const handleImport = async (file: File) => {
    setImporting(true);
    setError(null);
    try {
      const imported = await importLedgerWorkbook(token, file);
      setResult(imported);
      message.success(
        t('importSuccess', {
          tables: imported.tablesImported,
          versions: imported.versionsCreated,
          rows: imported.rowsImported,
        }),
      );
      await loadReview();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setImporting(false);
    }
    return false;
  };

  const handlePublish = async () => {
    if (!period) return;
    setPublishing(true);
    setError(null);
    try {
      const release = await publishLedgerRelease(token, period);
      message.success(t('publishSuccess', { version: release.version }));
      await loadReview(period);
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setPublishing(false);
    }
  };

  const columns = [
    { title: t('objectType'), dataIndex: 'objectType', key: 'objectType' },
    { title: t('sheetName'), dataIndex: 'sheetName', key: 'sheetName' },
    {
      title: t('nature'),
      dataIndex: 'nature',
      key: 'nature',
      render: (value: string | null) => (
        <Tag color={natureColor(value)}>{t(natureKey(value))}</Tag>
      ),
    },
    {
      title: t('periodCol'),
      dataIndex: 'period',
      key: 'period',
      render: (value: string | null) => value ?? t('archive'),
    },
    { title: t('rowCount'), dataIndex: 'rowCount', key: 'rowCount' },
  ];

  return (
    <Space direction="vertical" size="middle" style={{ width: '100%' }}>
      <Upload.Dragger
        accept=".xlsx"
        disabled={importing || !token}
        showUploadList={false}
        beforeUpload={(file) => {
          void handleImport(file);
          return false;
        }}
      >
        <p className="ant-upload-drag-icon">
          <InboxOutlined />
        </p>
        <p className="ant-upload-text">{t('uploadTitle')}</p>
        <p className="ant-upload-hint">{t('uploadHint')}</p>
      </Upload.Dragger>

      {error ? <Alert type="error" showIcon message={error} /> : null}

      {result ? (
        <>
          <Typography.Text type="secondary">
            {t('importSummary', {
              tables: result.tablesImported,
              versions: result.versionsCreated,
              rows: result.rowsImported,
            })}
          </Typography.Text>
          <Table<LedgerLandedTable>
            size="small"
            rowKey={(record) => `${record.objectType}:${record.period ?? ''}`}
            pagination={{ pageSize: 10, showSizeChanger: false }}
            dataSource={result.tables}
            columns={columns}
          />
        </>
      ) : null}

      <div>
        <Typography.Title level={5} style={{ marginTop: 0 }}>
          {t('releaseTitle')}
        </Typography.Title>
        <Space wrap>
          <Select
            style={{ width: 160 }}
            placeholder={t('period')}
            value={period}
            onChange={(value) => {
              setPeriod(value);
              void loadReview(value);
            }}
            options={(review?.periods ?? []).map((item) => ({
              value: item,
              label: item,
            }))}
          />
          <Button
            type="primary"
            loading={publishing}
            disabled={!period || !token}
            onClick={() => void handlePublish()}
          >
            {t('publish')}
          </Button>
        </Space>
        {review?.current ? (
          <Typography.Paragraph type="secondary" style={{ marginTop: 8 }}>
            {t('currentRelease', {
              version: review.current.version,
              count: review.current.sources.length,
            })}
          </Typography.Paragraph>
        ) : (
          <Typography.Paragraph type="secondary" style={{ marginTop: 8 }}>
            {t('noRelease')}
          </Typography.Paragraph>
        )}
      </div>
    </Space>
  );
}
