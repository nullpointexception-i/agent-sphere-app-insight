import { useIntl } from '@umijs/max';
import { Alert, Button, Input, Modal, Space, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { useReportDownload } from '@/hooks/useReportHistory';
import type { ReportItem } from '@/services/insight';
import { useShell } from '@/shell/context';

type ReportRef = Pick<ReportItem, 'id' | 'period'>;

export function ReportExportButton({ report }: { report: ReportRef }) {
  const intl = useIntl();
  const [open, setOpen] = useState(false);
  return (
    <>
      <Button type="link" size="small" onClick={() => setOpen(true)}>
        {intl.formatMessage({ id: 'pages.reports.download' })}
      </Button>
      {open && <ActiveExport report={report} onClose={() => setOpen(false)} />}
    </>
  );
}

// Unmounting the dialog discards the name and invalidates any pending file.
function ActiveExport({
  report,
  onClose,
}: {
  report: ReportRef;
  onClose: () => void;
}) {
  const token = useShell().getToken();
  const { download, downloadFailure } = useReportDownload(token);
  const [busy, setBusy] = useState(false);
  const submit = async (reporter: string) => {
    if (busy) return;
    setBusy(true);
    if (await download(report, reporter)) onClose();
    else setBusy(false);
  };
  return (
    <ReportExportDialog
      open
      report={report}
      busy={busy}
      failed={Boolean(downloadFailure)}
      onCancel={onClose}
      onSubmit={submit}
    />
  );
}

export function ReportExportDialog({
  open,
  report,
  busy,
  failed,
  onCancel,
  onSubmit,
}: {
  open: boolean;
  report?: ReportRef;
  busy: boolean;
  failed?: boolean;
  onCancel: () => void;
  onSubmit: (reporter: string) => void;
}) {
  const intl = useIntl();
  const [reporter, setReporter] = useState('');
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (open) setReporter('');
  }, [open, report?.id]);

  return (
    <Modal
      open={open}
      title={t('pages.reports.export.title')}
      okText={t('pages.reports.export.confirm')}
      cancelText={t('pages.reports.export.cancel')}
      confirmLoading={busy}
      onOk={() => onSubmit(reporter)}
      onCancel={onCancel}
    >
      <Space orientation="vertical" style={{ width: '100%' }}>
        <Typography.Text>
          {t('pages.reports.export.description')}
        </Typography.Text>
        {failed && (
          <Alert type="error" title={t('pages.reports.downloadFailed')} />
        )}
        <Input
          disabled={busy}
          aria-label={t('pages.reports.export.reporter')}
          maxLength={120}
          placeholder={t('pages.reports.export.reporterPlaceholder')}
          value={reporter}
          onChange={(event) => setReporter(event.target.value)}
        />
        <Typography.Text type="secondary">
          {t('pages.reports.export.offlineHint')}
        </Typography.Text>
      </Space>
    </Modal>
  );
}
