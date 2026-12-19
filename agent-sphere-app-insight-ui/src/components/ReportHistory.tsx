import { useIntl } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Input,
  Select,
  Space,
  Table,
  type TableColumnsType,
  Typography,
} from 'antd';
import type { ReactNode } from 'react';
import { REPORT_HISTORY_ID } from '@/constants/pages';
import type { useReportHistory } from '@/hooks/useReportHistory';
import type { ReportItem } from '@/services/insight';
import {
  HISTORY_VIEWS,
  perspectiveLabel,
  reportLabel,
  reportVersion,
  sectionLabel,
} from './reportHistoryModel';

const REVIEW_STATES = ['DRAFT', 'REVIEWED', 'PUBLISHED', 'ARCHIVED'];

export function ReportHistory({
  history,
  columns,
  children,
}: {
  history: ReturnType<typeof useReportHistory>;
  columns: TableColumnsType<ReportItem>;
  children?: ReactNode;
}) {
  const intl = useIntl();
  const t = (id: string) => intl.formatMessage({ id });
  const { query, filter, reports, loading, failed, hasMore, downloadFailure } =
    history;
  const title = t('pages.reports.history.title');
  return (
    <section id={REPORT_HISTORY_ID} tabIndex={-1} aria-label={title}>
      <Card size="small" title={title} style={{ marginBottom: 16 }}>
        <Space wrap style={{ marginBottom: 12 }}>
          <label htmlFor={`${REPORT_HISTORY_ID}-month`}>
            {t('pages.reports.history.month')}{' '}
            <Input
              id={`${REPORT_HISTORY_ID}-month`}
              type="month"
              allowClear
              style={{ width: 172 }}
              value={query.period ?? ''}
              onChange={(event) =>
                filter({ period: event.target.value || undefined })
              }
            />
          </label>
          <Select
            allowClear
            aria-label={t('pages.reports.history.perspective')}
            placeholder={t('pages.reports.history.perspective')}
            style={{ minWidth: 188 }}
            options={HISTORY_VIEWS.map((value) => ({
              value,
              label: perspectiveLabel(value, t),
            }))}
            value={query.perspective}
            onChange={(perspective) => filter({ perspective })}
          />
          <Select
            allowClear
            aria-label={t('pages.reports.review')}
            placeholder={t('pages.reports.review')}
            style={{ width: 145 }}
            options={REVIEW_STATES.map((value) => ({ value, label: value }))}
            value={query.reviewStatus}
            onChange={(reviewStatus) => filter({ reviewStatus })}
          />
          <Button onClick={history.refresh}>{t('common.refresh')}</Button>
          {children}
        </Space>
        {failed && (
          <Alert
            type="error"
            showIcon
            title={t('pages.reports.history.loadFailed')}
            action={
              <Button onClick={history.retry}>
                {t('pages.reports.history.retry')}
              </Button>
            }
          />
        )}
        {downloadFailure && (
          <Alert
            type="error"
            showIcon
            title={`${t('pages.reports.downloadFailed')} #${downloadFailure.id}`}
            action={
              <Button onClick={() => void history.download(downloadFailure)}>
                {t('pages.reports.history.retry')}
              </Button>
            }
          />
        )}
        <Table<ReportItem>
          size="small"
          rowKey="id"
          loading={loading}
          dataSource={reports}
          scroll={{ x: 1050 }}
          pagination={false}
          locale={{ emptyText: t('pages.reports.empty') }}
          columns={[
            {
              title: t('pages.reports.history.number'),
              render: (_, row) => (
                <Space orientation="vertical" size={0}>
                  <Typography.Text strong>
                    {reportLabel(row, t)}
                  </Typography.Text>
                  <Typography.Text type="secondary">
                    {row.createdAt?.replace('T', ' ')} ·{' '}
                    {row.createdByName ?? '—'}
                  </Typography.Text>
                </Space>
              ),
            },
            {
              title: t('pages.reports.version'),
              render: (_, row) => (
                <Space orientation="vertical" size={0}>
                  <span>{reportVersion(row) || '—'}</span>
                  <Typography.Text type="secondary">
                    {(row.sections ?? [])
                      .map((section) => sectionLabel(row, section, t))
                      .join(' / ')}
                  </Typography.Text>
                </Space>
              ),
            },
            ...columns,
          ]}
        />
        {hasMore && !failed && (
          <Button loading={loading} onClick={history.more}>
            {t('pages.reports.history.more')}
          </Button>
        )}
      </Card>
    </section>
  );
}
