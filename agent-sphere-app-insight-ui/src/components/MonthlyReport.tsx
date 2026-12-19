import { useIntl } from '@umijs/max';
import { Alert, Button, Space, Spin, Typography } from 'antd';
import { useMemo } from 'react';
import { ReportEvidence } from '@/components/MetricEvidence';
import { ReportChapterProgress } from '@/components/ReportChapterProgress';
import { ReportExportButton } from '@/components/ReportExportDialog';
import { ReportSalesRankings } from '@/components/ReportSalesRankings';
import {
  chapterError,
  chapterOf,
  useMonthlyReport,
  useMultiChapterFacts,
} from '@/hooks/useMonthlyReport';
import type {
  DatasetPeriodItem,
  ReportOutlineRequest,
  ReportTemplateItem,
} from '@/services/insight';
import { useShell } from '@/shell/context';

interface Props {
  outline: ReportOutlineRequest;
  month: DatasetPeriodItem;
  template?: ReportTemplateItem;
  titles: Record<string, string>;
  onSaved: () => void;
}

export function MonthlyReport({
  outline,
  month,
  template,
  titles,
  onSaved,
}: Props) {
  const intl = useIntl();
  const token = useShell().getToken();
  const generation = useMonthlyReport(onSaved);
  const { report, html, busy, retry } = generation;
  const t = (id: string) => intl.formatMessage({ id });
  const version = useMemo(
    () => ({
      id: outline.datasetVersionId,
      version: month.version ?? '',
      asOf: month.asOf ?? '',
    }),
    [month, outline.datasetVersionId],
  );
  const { metricResultIds, packCode } = useMultiChapterFacts(outline, version);
  const usable = metricResultIds.length > 0;
  const versionLabel = month.version ?? String(outline.datasetVersionId);

  if (!token)
    return <Alert type="warning" title={t('pages.reports.noToken')} />;
  if (!usable) {
    return (
      <Typography.Text type="secondary">
        {t('pages.reports.outline.notGenerated')}
      </Typography.Text>
    );
  }
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      <Typography.Text>
        {intl.formatMessage(
          { id: 'pages.reports.monthly.multiFacts' },
          {
            period: outline.period,
            version: versionLabel,
            count: metricResultIds.length,
          },
        )}
      </Typography.Text>
      {!report && (
        <Button
          type="primary"
          loading={busy}
          onClick={() =>
            void generation.submit({
              ...outline,
              scope: 'ALL',
              packCode,
              metricResultIds,
              sectionTitles: titles,
              templateId: template?.id,
              templateVersion: template?.version,
            })
          }
        >
          {t('pages.reports.monthly.generateMulti')}
        </Button>
      )}
      {generation.error && (
        <Alert
          type="error"
          title={t(generation.error)}
          action={
            report ? (
              <Button onClick={generation.reload}>
                {t('pages.reports.monthly.reload')}
              </Button>
            ) : undefined
          }
        />
      )}
      {report?.status === 'GENERATING' && !generation.error ? (
        <Space>
          <Spin size="small" />
          {t('pages.reports.monthly.GENERATING')}
        </Space>
      ) : null}
      {report?.status === 'FAILED' ? (
        <Alert
          type="error"
          title={t('pages.reports.monthly.FAILED')}
          description={t(chapterError(chapterOf(report)?.error))}
          action={
            <Button onClick={() => void generation.reload()}>
              {t('pages.reports.monthly.reload')}
            </Button>
          }
        />
      ) : null}
      {report ? (
        <ReportChapterProgress
          report={report}
          busy={busy}
          onRetry={(sections) => void retry(sections)}
        />
      ) : null}
      {report && report.status !== 'GENERATING' && (
        <ReportExportButton key={report.id} report={report} />
      )}
      {report ? <ReportEvidence body={report.jsonBody} /> : null}
      {report ? <ReportSalesRankings report={report} /> : null}
      {html ? (
        <>
          <Typography.Text type="success">
            {t('pages.reports.monthly.multiVerified')}
          </Typography.Text>
          <iframe
            title={t('pages.reports.detailTitle')}
            srcDoc={html}
            sandbox=""
            style={{ width: '100%', height: 560, border: 0 }}
          />
        </>
      ) : null}
    </Space>
  );
}
