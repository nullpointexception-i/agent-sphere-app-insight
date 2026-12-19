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
  useOrderValue,
} from '@/hooks/useMonthlyReport';
import type {
  DatasetPeriodItem,
  ReportOutlineRequest,
  ReportTemplateItem,
} from '@/services/insight';

export function supportsOrderValue(outline: ReportOutlineRequest) {
  return (
    outline.perspective === 'SALES' &&
    outline.sections.length === 1 &&
    outline.sections[0] === 'ORDER_VALUE'
  );
}

interface Props {
  outline: ReportOutlineRequest;
  month: DatasetPeriodItem;
  template?: ReportTemplateItem;
  titles: Record<string, string>;
  onSaved: () => void;
}

const amount = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 6 });

export function OrderValueReport({
  outline,
  month,
  template,
  titles,
  onSaved,
}: Props) {
  const intl = useIntl();
  const t = (id: string) => intl.formatMessage({ id });
  const version = useMemo(
    () => ({
      id: outline.datasetVersionId,
      version: month.version ?? '',
      asOf: month.asOf ?? '',
    }),
    [month, outline.datasetVersionId],
  );
  const { fact, calculate, loading, error, packCode } = useOrderValue(
    outline,
    version,
  );
  const generation = useMonthlyReport(onSaved);
  const { report, html, busy, retry } = generation;
  const failure = generation.error ?? error;
  if (loading) return <Spin />;
  if (
    fact?.status !== 'COMPUTED' ||
    fact.value == null ||
    !Number.isFinite(fact.value) ||
    fact.numerator == null ||
    !Number.isFinite(fact.numerator) ||
    !fact.denominator ||
    !Number.isSafeInteger(fact.denominator) ||
    fact.denominator < 0 ||
    fact.unit !== 'CNY/ORDER'
  ) {
    return (
      <Space wrap>
        <Alert
          type="warning"
          title={t(error ?? 'pages.reports.monthly.unavailable')}
        />
        <Button onClick={calculate}>
          {t('pages.reports.monthly.calculate')}
        </Button>
      </Space>
    );
  }
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      <Typography.Text>
        {intl.formatMessage(
          { id: 'pages.reports.monthly.facts' },
          {
            net: amount.format(fact.numerator),
            count: amount.format(fact.denominator),
            value: amount.format(fact.value),
            result: String(fact.id),
          },
        )}
      </Typography.Text>
      <Typography.Text type="secondary">
        {intl.formatMessage(
          { id: 'pages.reports.monthly.version' },
          {
            version: String(version.id),
            asOf: version.asOf,
            definition: fact.metricVersion,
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
              metricResultIds: [fact.id],
              sectionTitles: titles,
              templateId: template?.id,
              templateVersion: template?.version,
            })
          }
        >
          {t('pages.reports.monthly.generate')}
        </Button>
      )}
      {failure && (
        <Alert
          type="error"
          title={t(failure)}
          action={
            report && (
              <Button onClick={generation.reload}>
                {t('pages.reports.monthly.reload')}
              </Button>
            )
          }
        />
      )}
      {report?.status === 'GENERATING' && !failure && (
        <Space>
          <Spin size="small" />
          {t('pages.reports.monthly.GENERATING')}
        </Space>
      )}
      {report?.status === 'FAILED' && (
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
      )}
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
      {report && <ReportEvidence body={report.jsonBody} />}
      {report && <ReportSalesRankings report={report} />}
      {html && (
        <>
          <Typography.Text type="success">
            {t('pages.reports.monthly.verified')}
          </Typography.Text>
          <iframe
            title={t('pages.reports.detailTitle')}
            srcDoc={html}
            sandbox=""
            style={{ width: '100%', height: 480, border: 0 }}
          />
        </>
      )}
    </Space>
  );
}
