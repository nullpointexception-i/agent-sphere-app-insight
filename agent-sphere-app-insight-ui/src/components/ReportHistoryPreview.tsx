import { useIntl } from '@umijs/max';
import { Alert, Button, Modal, Select, Space, Spin, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { getReport, getReportHtml, type ReportItem } from '@/services/insight';
import { useShell } from '@/shell/context';
import { ReportEvidence } from './MetricEvidence';
import { ReportCostExpenseRankings } from './ReportCostExpenseRankings';
import { ReportExportButton } from './ReportExportDialog';
import { ReportSalesRankings } from './ReportSalesRankings';
import { reportLabel, reportVersion } from './reportHistoryModel';

type Preview = { report: ReportItem; html: string };

export function ReportHistoryPreview({
  selected,
  reports,
  onSelect,
}: {
  selected: ReportItem;
  reports: ReportItem[];
  onSelect: (item?: ReportItem) => void;
}) {
  const intl = useIntl();
  const t = (id: string) => intl.formatMessage({ id });
  const token = useShell().getToken();
  const [shown, setShown] = useState<Preview>();
  const [failed, setFailed] = useState(false);
  const [loading, setLoading] = useState(false);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (!token) return;
    let active = true;
    setLoading(true);
    setFailed(false);
    // Commit the HTML and its evidence together; retain the last good pair on failure.
    Promise.all([
      getReport(token, selected.id),
      getReportHtml(token, selected.id),
    ])
      .then(([report, html]) => {
        if (!active) return;
        if (
          report?.id !== selected.id ||
          report.period !== selected.period ||
          report.status === 'GENERATING' ||
          typeof html !== 'string' ||
          !html.trim()
        ) {
          throw new Error('Invalid report snapshot');
        }
        setShown({ report, html });
      })
      .catch(() => {
        if (active) setFailed(true);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [token, selected, retry]);

  const feedback = failed ? (
    <Alert
      type="error"
      showIcon
      title={`${t('pages.reports.history.openFailed')} #${selected.id}`}
      action={
        <Button onClick={() => setRetry((value) => value + 1)}>
          {t('pages.reports.history.retry')}
        </Button>
      }
      closable={!shown}
      onClose={() => onSelect()}
    />
  ) : loading ? (
    <Spin size="small" />
  ) : null;
  if (!shown) return feedback;
  const { report, html } = shown;
  return (
    <Modal
      open
      title={t('pages.reports.detailTitle')}
      footer={null}
      width={920}
      onCancel={() => onSelect()}
    >
      <Space orientation="vertical" style={{ width: '100%' }}>
        <Space wrap>
          <Typography.Text strong>{reportLabel(report, t)}</Typography.Text>
          <Typography.Text>{reportVersion(report)}</Typography.Text>
          {report.perspective !== 'LEGACY' && (
            <ReportExportButton key={report.id} report={report} />
          )}
          <Select
            aria-label={t('pages.reports.history.switch')}
            placeholder={t('pages.reports.history.switch')}
            style={{ minWidth: 210 }}
            value={undefined}
            options={reports
              .filter(
                (row) => row.status !== 'GENERATING' && row.id !== report.id,
              )
              .map((row) => ({ value: row.id, label: reportLabel(row, t) }))}
            onChange={(id) => onSelect(reports.find((row) => row.id === id))}
          />
        </Space>
        {feedback}
        <ReportEvidence key={report.id} body={report.jsonBody} />
        <ReportSalesRankings key={`rank-${report.id}`} report={report} />
        <ReportCostExpenseRankings
          key={`cost-rank-${report.id}`}
          report={report}
        />
        <iframe
          title={t('pages.reports.detailTitle')}
          srcDoc={html}
          style={{ width: '100%', height: 480, border: 0 }}
          sandbox=""
        />
      </Space>
    </Modal>
  );
}
