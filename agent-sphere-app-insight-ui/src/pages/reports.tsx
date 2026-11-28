import { useIntl } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import {
  Alert,
  Button,
  Input,
  Modal,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  createReport,
  downloadReportHtml,
  getReportHtml,
  getReports,
  type ReportItem,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const DATASET_VERSION_KEY = 'insight.datasetVersionId';

export default function ReportsPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [period, setPeriod] = useState('2026-10');
  const [reports, setReports] = useState<ReportItem[]>([]);
  const [detail, setDetail] = useState<ReportItem | null>(null);
  const [htmlDetail, setHtmlDetail] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  const datasetVersionId = Number(
    localStorage.getItem(DATASET_VERSION_KEY) ?? 0,
  );

  const load = () => {
    if (!token) return;
    getReports(token)
      .then((items: ReportItem[]) => setReports(items))
      .catch(() => setReports([]));
  };

  useEffect(() => {
    load();
  }, [token]);

  const create = async () => {
    if (!token) {
      setError(t('pages.reports.noToken'));
      return;
    }
    if (!Number.isFinite(datasetVersionId) || datasetVersionId <= 0) {
      setError(t('pages.reports.noDataset'));
      return;
    }
    setCreating(true);
    setError(null);
    try {
      await createReport(token, {
        period,
        datasetVersionId,
        scope: 'ALL',
      });
      load();
    } catch {
      setError(t('pages.reports.createFailed'));
    } finally {
      setCreating(false);
    }
  };

  const view = async (row: ReportItem) => {
    setDetail(row);
    setHtmlDetail(null);
    if (!token) {
      return;
    }
    try {
      setHtmlDetail(await getReportHtml(token, row.id));
    } catch {
      setHtmlDetail('');
    }
  };

  const download = async (row: ReportItem) => {
    if (!token) {
      return;
    }
    try {
      const blob = await downloadReportHtml(token, row.id);
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `report-${row.period}-${row.id}.html`;
      link.click();
      URL.revokeObjectURL(url);
    } catch {
      setError(t('pages.reports.downloadFailed'));
    }
  };

  const columns: TableColumnsType<ReportItem> = [
    { title: t('pages.reports.period'), dataIndex: 'period', width: 120 },
    { title: t('pages.reports.scope'), dataIndex: 'scope', width: 120 },
    {
      title: t('pages.reports.status'),
      dataIndex: 'status',
      width: 120,
      render: (value: string) => <Tag>{value}</Tag>,
    },
    { title: t('pages.reports.version'), dataIndex: 'datasetVersion' },
    { title: t('pages.reports.createdAt'), dataIndex: 'createdAt' },
    {
      title: '',
      width: 170,
      render: (_, row) => (
        <Space size={0}>
          <Button type="link" size="small" onClick={() => void view(row)}>
            {t('pages.reports.view')}
          </Button>
          <Button type="link" size="small" onClick={() => void download(row)}>
            {t('pages.reports.download')}
          </Button>
        </Space>
      ),
    },
  ];

  return (
    <PageShell
      title={t('pages.reports.title')}
      description={t('pages.reports.description')}
    >
      <Space style={{ marginBottom: 16 }}>
        <Input
          value={period}
          onChange={(event) => setPeriod(event.target.value)}
          placeholder="2026-10"
          style={{ width: 140 }}
        />
        <Button type="primary" loading={creating} onClick={create}>
          {t('pages.reports.create')}
        </Button>
      </Space>

      {error ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.reports.errorTitle')}
          description={error}
        />
      ) : null}

      <Table
        size="small"
        rowKey="id"
        columns={columns}
        dataSource={reports}
        pagination={false}
        locale={{ emptyText: t('pages.reports.empty') }}
      />

      <Modal
        open={Boolean(detail)}
        title={t('pages.reports.detailTitle')}
        footer={null}
        width={720}
        onCancel={() => setDetail(null)}
      >
        {htmlDetail ? (
          <iframe
            title={t('pages.reports.detailTitle')}
            srcDoc={htmlDetail}
            style={{ width: '100%', height: 480, border: 0 }}
            sandbox=""
          />
        ) : (
          <Typography.Paragraph copyable={Boolean(detail?.jsonBody)}>
            {detail?.jsonBody ?? ''}
          </Typography.Paragraph>
        )}
      </Modal>
    </PageShell>
  );
}
