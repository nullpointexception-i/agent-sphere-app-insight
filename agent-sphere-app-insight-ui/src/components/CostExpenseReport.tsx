import { useIntl } from '@umijs/max';
import { Alert, Button, Space, Spin, Typography } from 'antd';
import { useMemo } from 'react';
import { ReportEvidence } from '@/components/MetricEvidence';
import { ReportChapterProgress } from '@/components/ReportChapterProgress';
import { ReportCostExpenseRankings } from '@/components/ReportCostExpenseRankings';
import { ReportExportButton } from '@/components/ReportExportDialog';
import {
  chapterError,
  chapterOf,
  useCostExpense,
  useMonthlyReport,
} from '@/hooks/useMonthlyReport';
import type {
  DatasetPeriodItem,
  ReportOutlineRequest,
  ReportTemplateItem,
} from '@/services/insight';

export function supportsCostExpense(outline: ReportOutlineRequest) {
  return (
    outline.perspective !== 'SALES' &&
    (outline.costRankings?.length || outline.expenseRankings?.length)
  );
}

interface Props {
  outline: ReportOutlineRequest;
  month: DatasetPeriodItem;
  template?: ReportTemplateItem;
  titles: Record<string, string>;
  onSaved: () => void;
}

export function CostExpenseReport({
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
  const { facts, calculate, loading, error, packCode } = useCostExpense(
    outline,
    version,
  );
  const generation = useMonthlyReport(onSaved);
  const { report, html, busy, retry } = generation;
  const complete =
    facts.length ===
      (outline.costRankings?.length ? 1 : 0) +
        (outline.expenseRankings?.length ? 1 : 0) &&
    facts.every(
      (fact) =>
        fact.status === 'COMPUTED' &&
        fact.value != null &&
        Number.isFinite(fact.value),
    );
  if (loading) return <Spin />;
  if (!complete) {
    return (
      <Space wrap>
        <Alert
          type="warning"
          title={t(error ?? 'pages.reports.monthly.costUnavailable')}
        />
        <Button onClick={() => void calculate()}>
          {t('pages.reports.monthly.calculateCost')}
        </Button>
      </Space>
    );
  }
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      <Typography.Text>
        {intl.formatMessage(
          { id: 'pages.reports.monthly.costFacts' },
          {
            facts: facts
              .map((fact) => {
                const label = t(
                  fact.metricCode === 'DIRECT_COST'
                    ? 'pages.reports.rank.cost.DIRECT_COST'
                    : 'pages.reports.rank.expense.VARIABLE_COST',
                );
                return `${label}: ${fact.value} ${fact.unit} · #${fact.id}`;
              })
              .join(' · '),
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
              metricResultIds: facts.map((fact) => fact.id),
              sectionTitles: titles,
              templateId: template?.id,
              templateVersion: template?.version,
            })
          }
        >
          {t('pages.reports.monthly.generateCost')}
        </Button>
      )}
      {(generation.error ?? error) && (
        <Alert
          type="error"
          title={t(generation.error ?? error ?? 'pages.reports.createFailed')}
          action={
            report && (
              <Button onClick={generation.reload}>
                {t('pages.reports.monthly.reload')}
              </Button>
            )
          }
        />
      )}
      {report?.status === 'GENERATING' && !generation.error && (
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
      {report && <ReportCostExpenseRankings report={report} />}
      {html && (
        <>
          <Typography.Text type="success">
            {t('pages.reports.monthly.costVerified')}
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
