import { useIntl } from '@umijs/max';
import { Alert, Modal, Table, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { useApiErrorText } from '@/hooks/useApiErrorText';
import { getReportDrill, type ReportDrill } from '@/services/reportApi';

/** Read-only drill of the frozen source rows behind a report chart. */
export function ReportDrillModal({
  reportId,
  sheet,
  period,
  token,
  onClose,
}: {
  reportId: number;
  sheet: string | null;
  period: string;
  token: string;
  onClose: () => void;
}) {
  const intl = useIntl();
  const apiErrorText = useApiErrorText();
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.reports.drill.${key}` });
  const [drill, setDrill] = useState<ReportDrill | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    if (!sheet || !token) return;
    let alive = true;
    setError(null);
    void (async () => {
      try {
        const next = await getReportDrill(token, reportId, sheet, period);
        if (alive) setDrill(next);
      } catch (e) {
        if (alive) setError(apiErrorText(e));
      }
    })();
    return () => {
      alive = false;
    };
  }, [sheet, token, reportId, period, apiErrorText]);
  return (
    <Modal
      open={Boolean(sheet)}
      onCancel={onClose}
      footer={null}
      width={760}
      title={sheet ?? ''}
    >
      <Alert
        type="info"
        showIcon
        message={t('frozen')}
        style={{ marginBottom: 12 }}
      />
      {error ? <Alert type="error" showIcon message={error} /> : null}
      {drill ? (
        <>
          <Typography.Paragraph type="secondary">
            {drill.sheet} · {drill.period} · {drill.rows.length} {t('rows')}
          </Typography.Paragraph>
          <Table
            size="small"
            pagination={{ pageSize: 10, showSizeChanger: false }}
            rowKey={(row) => JSON.stringify(row)}
            dataSource={drill.rows}
            columns={drill.columns.map((column) => ({
              title: column,
              dataIndex: column,
              key: column,
            }))}
            scroll={{ x: 'max-content' }}
          />
        </>
      ) : null}
    </Modal>
  );
}
