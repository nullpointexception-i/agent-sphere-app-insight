import { useIntl, useNavigate } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import { Button, Space, Tag, Typography } from 'antd';
import { useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { ReportExportButton } from '@/components/ReportExportDialog';
import { ReportHistory } from '@/components/ReportHistory';
import { ReportHistoryComparison } from '@/components/ReportHistoryComparison';
import { ReportHistoryPreview } from '@/components/ReportHistoryPreview';
import { ReportOutline } from '@/components/ReportOutline';
import { ReportReviewPanel } from '@/components/ReportReviewPanel';
import { chapterError, chapterOf } from '@/hooks/useMonthlyReport';
import { useReportHistory } from '@/hooks/useReportHistory';
import {
  getReportReview,
  type ReportItem,
  type ReportReview,
  reviewReport,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function ReportsPage() {
  const shell = useShell();
  const user = shell.getUser();
  const signedIn = Boolean(shell.getToken());
  return <ReportsWorkspace key={`${user.tenantId}:${user.id}:${signedIn}`} />;
}

function ReportsWorkspace() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const history = useReportHistory(token);
  const { reports, download } = history;
  const [detail, setDetail] = useState<ReportItem>();
  const [reviewTarget, setReviewTarget] = useState<ReportItem | null>(null);
  const [reviewCheck, setReviewCheck] = useState<ReportReview>();
  const [reviewLoading, setReviewLoading] = useState(false);
  const [reviewBusy, setReviewBusy] = useState(false);
  const [reviewError, setReviewError] = useState<string>();
  const t = (id: string) => intl.formatMessage({ id });

  const load = () => {
    history.refresh();
  };

  const openReviewCheck = async (row: ReportItem) => {
    if (!token) return;
    setReviewTarget(row);
    setReviewCheck(undefined);
    setReviewError(undefined);
    setReviewLoading(true);
    try {
      setReviewCheck(await getReportReview(token, row.id));
    } catch {
      setReviewError('pages.reports.reviewCheck.failed');
    } finally {
      setReviewLoading(false);
    }
  };

  const closeReviewCheck = () => {
    setReviewTarget(null);
    setReviewCheck(undefined);
    setReviewError(undefined);
  };

  const review = async (status: 'REVIEWED' | 'PUBLISHED') => {
    if (!token || !reviewTarget || reviewBusy) return;
    setReviewBusy(true);
    setReviewError(undefined);
    try {
      const check = await getReportReview(token, reviewTarget.id);
      setReviewCheck(check);
      const allowed =
        status === 'REVIEWED' ? check.canSubmitReview : check.canPublish;
      if (!allowed) return;
      await reviewReport(token, reviewTarget.id, status);
      load();
      closeReviewCheck();
    } catch {
      setReviewError('pages.reports.reviewCheck.failed');
    } finally {
      setReviewBusy(false);
    }
  };

  const columns: TableColumnsType<ReportItem> = [
    {
      title: t('pages.reports.status'),
      dataIndex: 'status',
      width: 100,
      render: (value: string, row) =>
        value === 'FAILED' || value === 'GENERATING' ? (
          <Space orientation="vertical" size={0}>
            <Tag color={value === 'FAILED' ? 'error' : 'processing'}>
              {t(`pages.reports.monthly.${value}`)}
            </Tag>
            {value === 'FAILED' && (
              <Typography.Text type="danger">
                {t(chapterError(chapterOf(row)?.error))}
              </Typography.Text>
            )}
          </Space>
        ) : (
          <Tag>{value}</Tag>
        ),
    },
    {
      title: t('pages.reports.review'),
      dataIndex: 'reviewStatus',
      width: 120,
      render: (value: string | null | undefined) => (
        <Tag>{value ?? 'DRAFT'}</Tag>
      ),
    },
    {
      title: '',
      width: 280,
      render: (_, row) =>
        row.status === 'GENERATING' ? (
          <Button type="link" size="small" onClick={load}>
            {t('pages.reports.monthly.reload')}
          </Button>
        ) : (
          <Space size={0}>
            <Button type="link" size="small" onClick={() => setDetail(row)}>
              {t('pages.reports.view')}
            </Button>
            {row.perspective === 'LEGACY' ? (
              <Button
                type="link"
                size="small"
                onClick={() => void download(row)}
              >
                {t('pages.reports.download')}
              </Button>
            ) : (
              <ReportExportButton report={row} />
            )}
            <Button
              type="link"
              size="small"
              onClick={() => void openReviewCheck(row)}
            >
              {t('pages.reports.reviewCheck.open')}
            </Button>
          </Space>
        ),
    },
  ];

  return (
    <PageShell
      title={t('menu.reports')}
      description={t('pages.reports.description')}
    >
      <ReportOutline onSaved={load} />
      <ReportHistory history={history} columns={columns}>
        {detail && (
          <ReportHistoryPreview
            selected={detail}
            reports={reports}
            onSelect={setDetail}
          />
        )}
        <Button onClick={() => navigate('/deliveries')}>
          {t('menu.deliveries')}
        </Button>
        <Button onClick={() => navigate('/budgets')}>
          {t('menu.budgets')}
        </Button>
      </ReportHistory>

      <ReportHistoryComparison reports={reports} />

      {reviewTarget ? (
        <ReportReviewPanel
          open
          report={reviewTarget}
          review={reviewCheck}
          loading={reviewLoading}
          busy={reviewBusy}
          error={reviewError}
          onClose={closeReviewCheck}
          onAction={(status) => void review(status)}
        />
      ) : null}
    </PageShell>
  );
}
